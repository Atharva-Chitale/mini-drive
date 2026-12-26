package com.minidrive.chunk;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ChunkRepository {

    private final JdbcClient jdbc;

    public ChunkRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Which of these chunks does THIS user not have to send? Returns hash -> size.
     * That is what they uploaded, plus what is already in the file they are changing.
     * fileId is null for a new file.
     */
    public Map<String, Integer> findSizes(long userId, Long fileId, Collection<String> hashes) {
        Map<String, Integer> sizes = new HashMap<>();
        if (hashes.isEmpty()) {
            return sizes; // "IN ()" is not valid SQL
        }
        jdbc.sql("""
                SELECT c.hash, c.size_bytes
                FROM chunks c
                WHERE c.hash IN (:hashes)
                  AND (
                    EXISTS (
                      SELECT 1 FROM user_chunks uc
                      WHERE uc.chunk_hash = c.hash AND uc.user_id = :userId)
                    OR EXISTS (
                      SELECT 1 FROM version_chunks vc
                      JOIN file_versions v ON v.id = vc.version_id
                      JOIN files f ON f.id = v.file_id
                      LEFT JOIN file_shares s ON s.file_id = f.id AND s.user_id = :userId
                      WHERE vc.chunk_hash = c.hash
                        AND f.id = CAST(:fileId AS BIGINT)
                        AND f.trashed_at IS NULL
                        AND (f.owner_id = :userId OR s.can_edit)))
                """)
                .param("userId", userId)
                .param("fileId", fileId)
                .param("hashes", hashes)
                .query(row -> {
                    sizes.put(row.getString("hash"), row.getInt("size_bytes"));
                });
        return sizes;
    }

    public long sumUploadedBytes(long userId) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(c.size_bytes), 0)
                FROM user_chunks uc
                JOIN chunks c ON c.hash = uc.chunk_hash
                WHERE uc.user_id = :userId
                """)
                .param("userId", userId)
                .query(Long.class)
                .single();
    }

    /** Returns true if we already hold this chunk. The new time keeps cleanup away from it. */
    public boolean markUsed(String hash) {
        int rows = jdbc.sql("UPDATE chunks SET last_used_at = now() WHERE hash = :hash")
                .param("hash", hash)
                .update();
        return rows == 1;
    }

    /** Returns false if another request saved the same chunk first. */
    public boolean create(String hash, int sizeBytes, String storageKey) {
        int rows = jdbc.sql("""
                INSERT INTO chunks (hash, size_bytes, storage_key)
                VALUES (:hash, :sizeBytes, :storageKey)
                ON CONFLICT (hash) DO NOTHING
                """)
                .param("hash", hash)
                .param("sizeBytes", sizeBytes)
                .param("storageKey", storageKey)
                .update();
        return rows == 1;
    }

    public void addToUser(long userId, String hash) {
        jdbc.sql("""
                INSERT INTO user_chunks (user_id, chunk_hash)
                VALUES (:userId, :hash)
                ON CONFLICT DO NOTHING
                """)
                .param("userId", userId)
                .param("hash", hash)
                .update();
    }
}
