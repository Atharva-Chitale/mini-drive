package com.minidrive.file;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.minidrive.ApiException;
import com.minidrive.chunk.ChunkRepository;
import com.minidrive.chunk.Sha256;
import com.minidrive.folder.FolderInfo;
import com.minidrive.folder.FolderRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class FileService {

    private static final long MAX_FILE_BYTES = 25 * 1024 * 1024;

    private final FileRepository files;
    private final ChunkRepository chunks;
    private final FolderRepository folders;

    public FileService(FileRepository files, ChunkRepository chunks, FolderRepository folders) {
        this.files = files;
        this.chunks = chunks;
        this.folders = folders;
    }

    /** Saves a new file or a new version. Either everything is saved or nothing is. */
    @Transactional
    public SavedVersion complete(long userId, CompleteRequest request) {
        String manifestHash = hashOfList(request.hashes());

        if (request.fileId() == null) {
            long fileId = createFile(userId, request.folderId(), request.name());
            return saveVersion(userId, fileId, 1, request.hashes(), manifestHash);
        }

        long fileId = request.fileId();
        int latestVersion = lockAndGetLatestVersion(userId, fileId);

        // Same content as the latest version: the browser is repeating a save that already worked.
        if (manifestHash.equals(files.findManifestHash(fileId, latestVersion))) {
            return new SavedVersion(fileId, latestVersion);
        }
        if (request.baseVersion() != latestVersion) {
            throw new ApiException(HttpStatus.CONFLICT, "NEWER_VERSION");
        }
        return saveVersion(userId, fileId, latestVersion + 1, request.hashes(), manifestHash);
    }

    public FolderContents openFolder(long userId, Long folderId) {
        List<FolderInfo> path = List.of();
        if (folderId != null) {
            path = folders.findPath(userId, folderId);
            if (path.isEmpty()) {
                throw notFound();
            }
        }
        return new FolderContents(
                path, folders.findInside(userId, folderId), files.findInside(userId, folderId));
    }

    public FolderContents search(long userId, String text) {
        return new FolderContents(List.of(), List.of(), files.search(userId, text));
    }

    /** Only marks the file. Its chunks stay, because other files may use them. */
    public void moveToTrash(long userId, long fileId) {
        if (!files.moveToTrash(userId, fileId)) {
            throw notFound();
        }
    }

    public FileDetails getDetails(long userId, long fileId) {
        SharedFile file = files.findFile(userId, fileId).orElseThrow(this::notFound);
        List<VersionInfo> versions = files.findVersions(userId, fileId);
        return new FileDetails(file.id(), file.name(), file.ownerEmail(),
                file.owned(), file.canEdit(), file.latestVersion(), versions);
    }

    public StoredVersion getVersion(long userId, long fileId, int version) {
        return files.findVersion(userId, fileId, version).orElseThrow(this::notFound);
    }

    /** Copies only the chunk list of the old version into a new version. No bytes move. */
    @Transactional
    public SavedVersion restore(long userId, long fileId, int version) {
        int latestVersion = lockAndGetLatestVersion(userId, fileId);
        StoredVersion old = getVersion(userId, fileId, version);

        // The latest version already has this content, for example after a double click.
        if (old.manifestHash().equals(files.findManifestHash(fileId, latestVersion))) {
            return new SavedVersion(fileId, latestVersion);
        }

        int newVersion = latestVersion + 1;
        long newVersionId = files.createVersion(
                fileId, newVersion, old.sizeBytes(), old.manifestHash(), userId);
        files.copyChunks(old.versionId(), newVersionId);
        return new SavedVersion(fileId, newVersion);
    }

    private int lockAndGetLatestVersion(long userId, long fileId) {
        return files.lockAndGetLatestVersion(userId, fileId).orElseThrow(this::notFound);
    }

    // Also used for someone else's file, so nobody learns that it exists.
    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private long createFile(long userId, Long folderId, String name) {
        if (folderId != null && !folders.exists(userId, folderId)) {
            throw notFound();
        }
        try {
            return files.createFile(userId, folderId, name);
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "NAME_TAKEN");
        }
    }

    private SavedVersion saveVersion(long userId, long fileId, int version,
                                     List<String> hashes, String manifestHash) {
        long sizeBytes = addUpSizes(userId, fileId, hashes);
        long versionId = files.createVersion(fileId, version, sizeBytes, manifestHash, userId);
        try {
            files.addChunks(versionId, hashes);
        } catch (DataIntegrityViolationException e) {
            // The cleanup job removed a chunk a moment ago. The browser will send it again.
            throw new ApiException(HttpStatus.CONFLICT, "CHUNKS_MISSING");
        }
        return new SavedVersion(fileId, version);
    }

    private long addUpSizes(long userId, long fileId, List<String> hashes) {
        Map<String, Integer> sizes = chunks.findSizes(userId, fileId, hashes);
        long total = 0;
        for (String hash : hashes) {
            Integer size = sizes.get(hash);
            if (size == null) {
                throw new ApiException(HttpStatus.CONFLICT, "CHUNKS_MISSING");
            }
            total += size;
        }
        if (total > MAX_FILE_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_BIG");
        }
        return total;
    }

    private String hashOfList(List<String> hashes) {
        String joined = String.join("\n", hashes);
        return Sha256.hash(joined.getBytes(StandardCharsets.UTF_8));
    }
}
