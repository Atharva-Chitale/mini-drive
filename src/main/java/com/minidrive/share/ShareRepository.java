package com.minidrive.share;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ShareRepository {

    private final JdbcClient jdbc;

    public ShareRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isOwner(long userId, long fileId) {
        return jdbc.sql("""
                SELECT EXISTS (
                  SELECT 1 FROM files
                  WHERE id = :fileId AND owner_id = :userId AND trashed_at IS NULL)
                """)
                .param("fileId", fileId)
                .param("userId", userId)
                .query(Boolean.class)
                .single();
    }

    public List<ShareInfo> findAll(long fileId) {
        return jdbc.sql("""
                SELECT u.id AS user_id, u.email, s.can_edit
                FROM file_shares s
                JOIN users u ON u.id = s.user_id
                WHERE s.file_id = :fileId
                ORDER BY u.email
                """)
                .param("fileId", fileId)
                .query(ShareInfo.class)
                .list();
    }

    /** Sharing again with the same person only changes view to edit, or edit to view. */
    public void save(long fileId, long userId, boolean canEdit) {
        jdbc.sql("""
                INSERT INTO file_shares (file_id, user_id, can_edit)
                VALUES (:fileId, :userId, :canEdit)
                ON CONFLICT (file_id, user_id) DO UPDATE SET can_edit = EXCLUDED.can_edit
                """)
                .param("fileId", fileId)
                .param("userId", userId)
                .param("canEdit", canEdit)
                .update();
    }

    public void delete(long fileId, long userId) {
        jdbc.sql("DELETE FROM file_shares WHERE file_id = :fileId AND user_id = :userId")
                .param("fileId", fileId)
                .param("userId", userId)
                .update();
    }
}
