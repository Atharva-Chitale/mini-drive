package com.minidrive.cleanup;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CleanupRepository {

    private final JdbcClient jdbc;

    public CleanupRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Their folders and files go too, because of ON DELETE CASCADE. */
    public int deleteOldDemoUsers(int hours) {
        return jdbc.sql("""
                DELETE FROM users
                WHERE is_demo AND created_at < now() - make_interval(hours => :hours)
                """)
                .param("hours", hours)
                .update();
    }

    /** Chunks that no version uses and that nobody has uploaded in the last hours. */
    public List<String> findUnusedChunks(int hours) {
        return jdbc.sql("""
                SELECT c.hash FROM chunks c
                WHERE c.last_used_at <= now() - make_interval(hours => :hours)
                  AND NOT EXISTS (SELECT 1 FROM version_chunks vc WHERE vc.chunk_hash = c.hash)
                """)
                .param("hours", hours)
                .query(String.class)
                .list();
    }

    /**
     * Deletes the chunk row and writes down its storage key, both in one statement.
     * It checks everything again, because the chunk may be in use by now.
     */
    public int deleteChunkRow(String hash, int hours) {
        return jdbc.sql("""
                WITH deleted AS (
                  DELETE FROM chunks c
                  WHERE c.hash = :hash
                    AND c.last_used_at <= now() - make_interval(hours => :hours)
                    AND NOT EXISTS (SELECT 1 FROM version_chunks vc WHERE vc.chunk_hash = c.hash)
                  RETURNING c.storage_key
                )
                INSERT INTO object_deletions (storage_key) SELECT storage_key FROM deleted
                """)
                .param("hash", hash)
                .param("hours", hours)
                .update();
    }

    public List<String> findKeysToDelete() {
        return jdbc.sql("SELECT storage_key FROM object_deletions")
                .query(String.class)
                .list();
    }

    public void keyIsDeleted(String storageKey) {
        jdbc.sql("DELETE FROM object_deletions WHERE storage_key = :storageKey")
                .param("storageKey", storageKey)
                .update();
    }
}
