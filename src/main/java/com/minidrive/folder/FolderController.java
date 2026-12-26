package com.minidrive.folder;

import java.util.List;

import com.minidrive.ApiException;
import com.minidrive.user.LoggedInUser;
import jakarta.validation.Valid;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/folders")
public class FolderController {

    private final FolderRepository folders;

    public FolderController(FolderRepository folders) {
        this.folders = folders;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FolderInfo create(@AuthenticationPrincipal LoggedInUser user,
                             @Valid @RequestBody CreateFolderRequest request) {
        Long parentId = request.parentId();
        if (parentId != null && !folders.exists(user.getId(), parentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        try {
            long id = folders.create(user.getId(), parentId, request.name());
            return new FolderInfo(id, request.name());
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "NAME_TAKEN");
        }
    }

    @PatchMapping("/{folderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rename(@AuthenticationPrincipal LoggedInUser user,
                       @PathVariable long folderId,
                       @Valid @RequestBody RenameFolderRequest request) {
        boolean renamed;
        try {
            renamed = folders.rename(user.getId(), folderId, request.name());
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "NAME_TAKEN");
        }
        if (!renamed) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /** The files inside go to the trash, so a wrong click can be undone. */
    @DeleteMapping("/{folderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@AuthenticationPrincipal LoggedInUser user, @PathVariable long folderId) {
        List<Long> folderIds = folders.lockWithSubfolders(user.getId(), folderId);
        if (folderIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        folders.moveFilesToTrash(folderIds);
        folders.delete(folderId);
    }
}
