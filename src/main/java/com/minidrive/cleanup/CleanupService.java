package com.minidrive.cleanup;

import java.io.IOException;

import com.minidrive.chunk.ChunkStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class CleanupService {

    private static final Logger log = LoggerFactory.getLogger(CleanupService.class);

    private final CleanupRepository cleanup;
    private final ChunkStore store;

    public CleanupService(CleanupRepository cleanup, ChunkStore store) {
        this.cleanup = cleanup;
        this.store = store;
    }

    /** The waiting hours protect uploads that are still running. */
    public void cleanUp(int hours) {
        int demoUsers = cleanup.deleteOldDemoUsers(hours);
        int chunks = deleteUnusedChunkRows(hours);
        int objects = deleteBytes();
        log.info("Cleanup: {} demo users, {} chunks, {} stored objects removed", demoUsers, chunks, objects);
    }

    private int deleteUnusedChunkRows(int hours) {
        int count = 0;
        for (String hash : cleanup.findUnusedChunks(hours)) {
            try {
                count += cleanup.deleteChunkRow(hash, hours);
            } catch (DataIntegrityViolationException e) {
                // A new version started to use this chunk just now, so the database kept it.
                log.info("Chunk {} is in use again", hash);
            }
        }
        return count;
    }

    // The keys are in a table, so if the server stops here, the next run finishes the work.
    private int deleteBytes() {
        int count = 0;
        for (String storageKey : cleanup.findKeysToDelete()) {
            try {
                store.delete(storageKey);
                cleanup.keyIsDeleted(storageKey);
                count++;
            } catch (IOException | RuntimeException e) {
                log.warn("Could not delete {}, the next run will try again", storageKey, e);
            }
        }
        return count;
    }
}
