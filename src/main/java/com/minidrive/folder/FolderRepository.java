package com.minidrive.folder;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class FolderRepository {

    private final JdbcClient jdbc;

    public FolderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Folders directly inside this folder. A null parentId means the top. */
    public List<FolderInfo> findInside(long ownerId, Long parentId) {
        // "IS NOT DISTINCT FROM" is like "=", but it also works when both sides are null.
        return jdbc.sql("""
                SELECT id, name FROM folders
                WHERE owner_id = :ownerId AND parent_id IS NOT DISTINCT FROM CAST(:parentId AS BIGINT)
                ORDER BY lower(name)
                """)
                .param("ownerId", ownerId)
                .param("parentId", parentId)
                .query(FolderInfo.class)
                .list();
    }

    /** All folders from the top down to this one. Empty if this user has no such folder. */
    public List<FolderInfo> findPath(long ownerId, long folderId) {
        return jdbc.sql("""
                WITH RECURSIVE path AS (
                  SELECT id, name, parent_id, 1 AS steps
                  FROM folders
                  WHERE id = :folderId AND owner_id = :ownerId
                  UNION ALL
                  SELECT parent.id, parent.name, parent.parent_id, path.steps + 1
                  FROM folders parent
                  JOIN path ON parent.id = path.parent_id
                )
                SELECT id, name FROM path ORDER BY steps DESC
                """)
                .param("folderId", folderId)
                .param("ownerId", ownerId)
                .query(FolderInfo.class)
                .list();
    }

    public boolean exists(long ownerId, long folderId) {
        return jdbc.sql("SELECT count(*) FROM folders WHERE id = :folderId AND owner_id = :ownerId")
                .param("folderId", folderId)
                .param("ownerId", ownerId)
                .query(Integer.class)
                .single() == 1;
    }

    /** Returns false if this user has no such folder. */
    public boolean rename(long ownerId, long folderId, String name) {
        int rows = jdbc.sql("UPDATE folders SET name = :name WHERE id = :folderId AND owner_id = :ownerId")
                .param("name", name)
                .param("folderId", folderId)
                .param("ownerId", ownerId)
                .update();
        return rows == 1;
    }

    /**
     * This folder and all folders inside it. Empty if this user has no such folder.
     * The lock stops new files from being added while we delete the folders.
     */
    public List<Long> lockWithSubfolders(long ownerId, long folderId) {
        return jdbc.sql("""
                WITH RECURSIVE inside AS (
                  SELECT id FROM folders WHERE id = :folderId AND owner_id = :ownerId
                  UNION ALL
                  SELECT child.id FROM folders child JOIN inside ON child.parent_id = inside.id
                )
                SELECT id FROM folders WHERE id IN (SELECT id FROM inside) FOR UPDATE
                """)
                .param("folderId", folderId)
                .param("ownerId", ownerId)
                .query(Long.class)
                .list();
    }

    /**
     * Moves every file in these folders to the trash. They lose their folder,
     * because it is about to go. A restored file then appears at the top.
     */
    public void moveFilesToTrash(List<Long> folderIds) {
        jdbc.sql("""
                UPDATE files SET trashed_at = COALESCE(trashed_at, now()), folder_id = NULL
                WHERE folder_id IN (:folderIds)
                """)
                .param("folderIds", folderIds)
                .update();
    }

    /** The folders inside go too, because of ON DELETE CASCADE. */
    public void delete(long folderId) {
        jdbc.sql("DELETE FROM folders WHERE id = :folderId")
                .param("folderId", folderId)
                .update();
    }

    public long create(long ownerId, Long parentId, String name) {
        return jdbc.sql("""
                INSERT INTO folders (owner_id, parent_id, name)
                VALUES (:ownerId, :parentId, :name)
                RETURNING id
                """)
                .param("ownerId", ownerId)
                .param("parentId", parentId)
                .param("name", name)
                .query(Long.class)
                .single();
    }
}
