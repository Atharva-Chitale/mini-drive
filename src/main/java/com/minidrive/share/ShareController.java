package com.minidrive.share;

import java.util.List;
import java.util.Locale;

import com.minidrive.ApiException;
import com.minidrive.file.FileRepository;
import com.minidrive.file.SharedFile;
import com.minidrive.user.LoggedInUser;
import com.minidrive.user.UserRepository;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ShareController {

    private final ShareRepository shares;
    private final FileRepository files;
    private final UserRepository users;

    public ShareController(ShareRepository shares, FileRepository files, UserRepository users) {
        this.shares = shares;
        this.files = files;
        this.users = users;
    }

    @GetMapping("/api/shared")
    public List<SharedFile> sharedWithMe(@AuthenticationPrincipal LoggedInUser user) {
        return files.findSharedWith(user.getId());
    }

    @GetMapping("/api/files/{fileId}/shares")
    public List<ShareInfo> list(@AuthenticationPrincipal LoggedInUser user, @PathVariable long fileId) {
        checkOwner(user, fileId);
        return shares.findAll(fileId);
    }

    @PostMapping("/api/files/{fileId}/shares")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void share(@AuthenticationPrincipal LoggedInUser user,
                      @PathVariable long fileId,
                      @Valid @RequestBody ShareRequest request) {
        checkOwner(user, fileId);
        LoggedInUser other = users.findByEmail(request.email().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NO_SUCH_USER"));
        if (other.getId() == user.getId()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OWN_EMAIL");
        }
        shares.save(fileId, other.getId(), request.canEdit());
    }

    @DeleteMapping("/api/files/{fileId}/shares/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stopSharing(@AuthenticationPrincipal LoggedInUser user,
                            @PathVariable long fileId,
                            @PathVariable long userId) {
        checkOwner(user, fileId);
        shares.delete(fileId, userId);
    }

    // Only the owner decides who sees a file. An editor cannot share it further.
    private void checkOwner(LoggedInUser user, long fileId) {
        if (!shares.isOwner(user.getId(), fileId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
