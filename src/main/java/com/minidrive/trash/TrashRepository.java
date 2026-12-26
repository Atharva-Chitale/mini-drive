package com.minidrive.trash;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TrashRepository {

    private final JdbcClient jdbc;

    public TrashRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<TrashedFile> findAll(long ownerId) {
        return jdbc.sql("""
                SELECT f.id, f.name, f.latest_version AS versions, v.size_bytes, f.trashed_at
                FROM files f
                JOIN file_versions v ON v.file_id = f.id AND v.version_no = f.latest_version
                WHERE f.owner_id = :ownerId AND f.trashed_at IS NOT NULL
                ORDER BY f.trashed_at DESC
                """)
                .param("ownerId", ownerId)
                .query(TrashedFile.class)
                .list();
    }

    /** Returns false if this user has no such file in the trash. */
    public boolean restore(long ownerId, long fileId) {
        int rows = jdbc.sql("""
                UPDATE files SET trashed_at = NULL
                WHERE id = :fileId AND owner_id = :ownerId AND trashed_at IS NOT NULL
                """)
                .param("fileId", fileId)
                .param("ownerId", ownerId)
                .update();
        return rows == 1;
    }

    /**
     * Forgets that this user uploaded the chunks of this file, so their storage gets free.
     * Chunks that another file of the same user needs are kept.
     */
    public void forgetChunks(long ownerId, long fileId) {
        jdbc.sql("""
                DELETE FROM user_chunks uc
                WHERE uc.user_id = :ownerId
                  AND EXISTS (
                    SELECT 1 FROM version_chunks vc
                    JOIN file_versions v ON v.id = vc.version_id
                    JOIN files f ON f.id = v.file_id
                    WHERE vc.chunk_hash = uc.chunk_hash
                      AND f.id = :fileId AND f.owner_id = :ownerId AND f.trashed_at IS NOT NULL)
                  AND NOT EXISTS (
                    SELECT 1 FROM version_chunks vc
                    JOIN file_versions v ON v.id = vc.version_id
                    JOIN files f ON f.id = v.file_id
                    WHERE vc.chunk_hash = uc.chunk_hash
                      AND f.id <> :fileId AND f.owner_id = :ownerId)
                """)
                .param("ownerId", ownerId)
                .param("fileId", fileId)
                .update();
    }

    /** Its versions and chunk lists go too, because of ON DELETE CASCADE. The chunks stay. */
    public boolean deleteForever(long ownerId, long fileId) {
        int rows = jdbc.sql("""
                DELETE FROM files
                WHERE id = :fileId AND owner_id = :ownerId AND trashed_at IS NOT NULL
                """)
                .param("fileId", fileId)
                .param("ownerId", ownerId)
                .update();
        return rows == 1;
    }
}
