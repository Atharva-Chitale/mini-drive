package com.minidrive.file;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import com.minidrive.chunk.ChunkStore;
import com.minidrive.limit.TrafficLimit;
import com.minidrive.user.LoggedInUser;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private final FileService fileService;
    private final FileRepository files;
    private final ChunkStore store;
    private final TrafficLimit trafficLimit;

    public FileController(FileService fileService, FileRepository files,
                          ChunkStore store, TrafficLimit trafficLimit) {
        this.fileService = fileService;
        this.files = files;
        this.store = store;
        this.trafficLimit = trafficLimit;
    }

    @GetMapping
    public FolderContents list(@AuthenticationPrincipal LoggedInUser user,
                               @RequestParam(required = false) Long folderId,
                               @RequestParam(defaultValue = "") String q) {
        if (!q.isBlank()) {
            return fileService.search(user.getId(), q.strip());
        }
        return fileService.openFolder(user.getId(), folderId);
    }

    @PostMapping("/complete")
    public SavedVersion complete(@AuthenticationPrincipal LoggedInUser user,
                                 @Valid @RequestBody CompleteRequest request) {
        return fileService.complete(user.getId(), request);
    }

    @GetMapping("/{fileId}")
    public FileDetails details(@AuthenticationPrincipal LoggedInUser user, @PathVariable long fileId) {
        return fileService.getDetails(user.getId(), fileId);
    }

    @DeleteMapping("/{fileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void moveToTrash(@AuthenticationPrincipal LoggedInUser user, @PathVariable long fileId) {
        fileService.moveToTrash(user.getId(), fileId);
    }

    @PostMapping("/{fileId}/versions/{version}/restore")
    public SavedVersion restore(@AuthenticationPrincipal LoggedInUser user,
                                @PathVariable long fileId,
                                @PathVariable int version) {
        return fileService.restore(user.getId(), fileId, version);
    }

    @GetMapping("/{fileId}/versions/{version}/download")
    public void download(@AuthenticationPrincipal LoggedInUser user,
                         @PathVariable long fileId,
                         @PathVariable int version,
                         HttpServletResponse response) throws IOException {
        StoredVersion stored = fileService.getVersion(user.getId(), fileId, version);
        trafficLimit.add(stored.sizeBytes());

        // "attachment" makes the browser save the file and never open it as a page.
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(stored.fileName(), StandardCharsets.UTF_8)
                .build();
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, disposition.toString());
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setContentLengthLong(stored.sizeBytes());

        // Only one chunk is in memory at a time.
        OutputStream output = response.getOutputStream();
        for (String storageKey : files.findStorageKeys(stored.versionId())) {
            output.write(store.get(storageKey));
        }
    }
}
