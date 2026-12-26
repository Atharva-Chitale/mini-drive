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

    /** Which of these chunks has THIS user uploaded? Returns hash -> size. */
    public Map<String, Integer> findSizes(long userId, Collection<String> hashes) {
        Map<String, Integer> sizes = new HashMap<>();
        if (hashes.isEmpty()) {
            return sizes; // "IN ()" is not valid SQL
        }
        jdbc.sql("""
                SELECT c.hash, c.size_bytes
                FROM user_chunks uc
                JOIN chunks c ON c.hash = uc.chunk_hash
                WHERE uc.user_id = :userId AND uc.chunk_hash IN (:hashes)
                """)
                .param("userId", userId)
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
