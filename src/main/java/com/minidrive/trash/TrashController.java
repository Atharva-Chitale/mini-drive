package com.minidrive.trash;

import java.util.List;

import com.minidrive.ApiException;
import com.minidrive.user.LoggedInUser;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/trash")
public class TrashController {

    private final TrashRepository trash;

    public TrashController(TrashRepository trash) {
        this.trash = trash;
    }

    @GetMapping
    public List<TrashedFile> list(@AuthenticationPrincipal LoggedInUser user) {
        return trash.findAll(user.getId());
    }

    @PostMapping("/{fileId}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restore(@AuthenticationPrincipal LoggedInUser user, @PathVariable long fileId) {
        boolean restored;
        try {
            restored = trash.restore(user.getId(), fileId);
        } catch (DuplicateKeyException e) {
            // A newer file already uses this name in the same folder.
            throw new ApiException(HttpStatus.CONFLICT, "NAME_TAKEN");
        }
        if (!restored) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    @DeleteMapping("/{fileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteForever(@AuthenticationPrincipal LoggedInUser user, @PathVariable long fileId) {
        trash.forgetChunks(user.getId(), fileId);
        if (!trash.deleteForever(user.getId(), fileId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
