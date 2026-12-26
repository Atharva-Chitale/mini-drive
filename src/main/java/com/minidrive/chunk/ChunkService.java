package com.minidrive.chunk;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.minidrive.ApiException;
import com.minidrive.limit.TrafficLimit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class ChunkService {

    private static final long MAX_USER_BYTES = 50 * 1024 * 1024;

    private final ChunkRepository chunks;
    private final ChunkStore store;
    private final TrafficLimit trafficLimit;

    public ChunkService(ChunkRepository chunks, ChunkStore store, TrafficLimit trafficLimit) {
        this.chunks = chunks;
        this.store = store;
        this.trafficLimit = trafficLimit;
    }

    public List<String> findMissing(long userId, Long fileId, List<String> hashes) {
        Set<String> knownHashes = chunks.findSizes(userId, fileId, hashes).keySet();

        List<String> missingHashes = new ArrayList<>();
        for (String hash : new LinkedHashSet<>(hashes)) { // a file can repeat a chunk
            if (!knownHashes.contains(hash)) {
                missingHashes.add(hash);
            }
        }
        return missingHashes;
    }

    /** The caller has already checked that the hash matches the bytes. */
    public void save(long userId, String hash, byte[] bytes) throws IOException {
        if (chunks.sumUploadedBytes(userId) + bytes.length > MAX_USER_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "STORAGE_FULL");
        }
        if (!chunks.markUsed(hash)) {
            storeNewChunk(hash, bytes);
        }
        chunks.addToUser(userId, hash);
    }

    private void storeNewChunk(String hash, byte[] bytes) throws IOException {
        trafficLimit.add(bytes.length);

        // The random part keeps a late delete of an old copy away from this new one.
        String storageKey = hash + "/" + UUID.randomUUID();
        store.put(storageKey, bytes);

        boolean created = chunks.create(hash, bytes.length, storageKey);
        if (!created) {
            store.delete(storageKey); // someone else saved it a moment earlier
        }
    }
}
