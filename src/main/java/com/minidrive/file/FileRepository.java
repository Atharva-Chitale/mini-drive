package com.minidrive.file;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class FileRepository {

    private static final String SELECT_FILES = """
            SELECT f.id, f.name, folder.name AS folder_name, f.latest_version,
                   v.size_bytes, v.created_at AS saved_at,
                   (SELECT count(*) FROM file_shares s WHERE s.file_id = f.id) AS shared_with
            FROM files f
            JOIN file_versions v ON v.file_id = f.id AND v.version_no = f.latest_version
            LEFT JOIN folders folder ON folder.id = f.folder_id
            WHERE f.owner_id = :ownerId AND f.trashed_at IS NULL
            """;

    /** The file, its owner and what this user may do with it. Only files this user can open. */
    private static final String SELECT_WITH_ACCESS = """
            SELECT f.id, f.name, owner.email AS owner_email,
                   f.owner_id = :userId AS owned,
                   (f.owner_id = :userId OR s.can_edit) AS can_edit,
                   f.latest_version, v.size_bytes, v.created_at AS saved_at
            FROM files f
            JOIN users owner ON owner.id = f.owner_id
            JOIN file_versions v ON v.file_id = f.id AND v.version_no = f.latest_version
            LEFT JOIN file_shares s ON s.file_id = f.id AND s.user_id = :userId
            WHERE f.trashed_at IS NULL
              AND (f.owner_id = :userId OR s.user_id IS NOT NULL)
            """;

    // The owner can do everything. Others need a row in file_shares.
    private static final String USER_CAN_VIEW = """
             AND f.trashed_at IS NULL
             AND (f.owner_id = :userId OR EXISTS (
                   SELECT 1 FROM file_shares s
                   WHERE s.file_id = f.id AND s.user_id = :userId))
            """;
    private static final String USER_CAN_EDIT = """
             AND f.trashed_at IS NULL
             AND (f.owner_id = :userId OR EXISTS (
                   SELECT 1 FROM file_shares s
                   WHERE s.file_id = f.id AND s.user_id = :userId AND s.can_edit))
            """;

    private final JdbcClient jdbc;
    private final JdbcTemplate jdbcTemplate;

    public FileRepository(JdbcClient jdbc, JdbcTemplate jdbcTemplate) {
        this.jdbc = jdbc;
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Files directly inside this folder. A null folderId means the top. */
    public List<FileInfo> findInside(long ownerId, Long folderId) {
        return jdbc.sql(SELECT_FILES + """
                  AND f.folder_id IS NOT DISTINCT FROM CAST(:folderId AS BIGINT)
                ORDER BY lower(f.name)
                """)
                .param("ownerId", ownerId)
                .param("folderId", folderId)
                .query(FileInfo.class)
                .list();
    }

    /** Looks in all folders. ILIKE ignores capital letters. */
    public List<FileInfo> search(long ownerId, String text) {
        // % and _ have a special meaning in LIKE, so make them normal characters.
        String safeText = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return jdbc.sql(SELECT_FILES + """
                  AND f.name ILIKE :pattern
                ORDER BY lower(f.name)
                """)
                .param("ownerId", ownerId)
                .param("pattern", "%" + safeText + "%")
                .query(FileInfo.class)
                .list();
    }

    public Optional<SharedFile> findFile(long userId, long fileId) {
        return jdbc.sql(SELECT_WITH_ACCESS + " AND f.id = :fileId")
                .param("userId", userId)
                .param("fileId", fileId)
                .query(SharedFile.class)
                .optional();
    }

    /** Files that other people shared with this user. */
    public List<SharedFile> findSharedWith(long userId) {
        return jdbc.sql(SELECT_WITH_ACCESS + " AND f.owner_id <> :userId ORDER BY lower(f.name), f.id")
                .param("userId", userId)
                .query(SharedFile.class)
                .list();
    }

    /** Returns false if this user has no such file. */
    public boolean moveToTrash(long ownerId, long fileId) {
        int rows = jdbc.sql("""
                UPDATE files SET trashed_at = now()
                WHERE id = :fileId AND owner_id = :ownerId AND trashed_at IS NULL
                """)
                .param("fileId", fileId)
                .param("ownerId", ownerId)
                .update();
        return rows == 1;
    }

    /** Newest version first. */
    public List<VersionInfo> findVersions(long userId, long fileId) {
        return jdbc.sql("""
                SELECT v.version_no AS version, v.size_bytes, v.created_at, saver.email AS saved_by
                FROM file_versions v
                JOIN files f ON f.id = v.file_id
                LEFT JOIN users saver ON saver.id = v.created_by
                WHERE f.id = :fileId
                """ + USER_CAN_VIEW + " ORDER BY v.version_no DESC")
                .param("fileId", fileId)
                .param("userId", userId)
                .query(VersionInfo.class)
                .list();
    }

    public Optional<StoredVersion> findVersion(long userId, long fileId, int version) {
        return jdbc.sql("""
                SELECT v.id AS version_id, f.name AS file_name, v.size_bytes, v.manifest_hash
                FROM file_versions v
                JOIN files f ON f.id = v.file_id
                WHERE f.id = :fileId AND v.version_no = :version
                """ + USER_CAN_VIEW)
                .param("fileId", fileId)
                .param("userId", userId)
                .param("version", version)
                .query(StoredVersion.class)
                .optional();
    }

    /** Where the bytes of each chunk are, in the order of the file. Empty for an empty file. */
    public List<String> findStorageKeys(long versionId) {
        return jdbc.sql("""
                SELECT c.storage_key
                FROM version_chunks vc
                JOIN chunks c ON c.hash = vc.chunk_hash
                WHERE vc.version_id = :versionId
                ORDER BY vc.position
                """)
                .param("versionId", versionId)
                .query(String.class)
                .list();
    }

    public long createFile(long ownerId, Long folderId, String name) {
        return jdbc.sql("""
                INSERT INTO files (owner_id, folder_id, name)
                VALUES (:ownerId, :folderId, :name)
                RETURNING id
                """)
                .param("ownerId", ownerId)
                .param("folderId", folderId)
                .param("name", name)
                .query(Long.class)
                .single();
    }

    /**
     * Locks the file row, so two saves of the same file run one after the other.
     * Empty if this user may not change the file.
     */
    public Optional<Integer> lockAndGetLatestVersion(long userId, long fileId) {
        return jdbc.sql("SELECT f.latest_version FROM files f WHERE f.id = :fileId"
                + USER_CAN_EDIT + " FOR UPDATE")
                .param("fileId", fileId)
                .param("userId", userId)
                .query(Integer.class)
                .optional();
    }

    public String findManifestHash(long fileId, int version) {
        return jdbc.sql("""
                SELECT manifest_hash FROM file_versions
                WHERE file_id = :fileId AND version_no = :version
                """)
                .param("fileId", fileId)
                .param("version", version)
                .query(String.class)
                .single();
    }

    public long createVersion(long fileId, int version, long sizeBytes, String manifestHash, long userId) {
        long versionId = jdbc.sql("""
                INSERT INTO file_versions (file_id, version_no, size_bytes, manifest_hash, created_by)
                VALUES (:fileId, :version, :sizeBytes, :manifestHash, :userId)
                RETURNING id
                """)
                .param("fileId", fileId)
                .param("version", version)
                .param("sizeBytes", sizeBytes)
                .param("manifestHash", manifestHash)
                .param("userId", userId)
                .query(Long.class)
                .single();

        jdbc.sql("UPDATE files SET latest_version = :version WHERE id = :fileId")
                .param("version", version)
                .param("fileId", fileId)
                .update();
        return versionId;
    }

    public void copyChunks(long fromVersionId, long toVersionId) {
        jdbc.sql("""
                INSERT INTO version_chunks (version_id, position, chunk_hash)
                SELECT :toVersionId, position, chunk_hash
                FROM version_chunks
                WHERE version_id = :fromVersionId
                """)
                .param("toVersionId", toVersionId)
                .param("fromVersionId", fromVersionId)
                .update();
    }

    /** Saves the ordered chunk list. A batch sends all rows together, which is much faster. */
    public void addChunks(long versionId, List<String> hashes) {
        List<Object[]> rows = new ArrayList<>();
        for (int position = 0; position < hashes.size(); position++) {
            rows.add(new Object[] {versionId, position, hashes.get(position)});
        }
        jdbcTemplate.batchUpdate(
                "INSERT INTO version_chunks (version_id, position, chunk_hash) VALUES (?, ?, ?)", rows);
    }
}
