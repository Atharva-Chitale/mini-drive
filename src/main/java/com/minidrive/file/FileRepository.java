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
                   v.size_bytes, v.created_at AS saved_at
            FROM files f
            JOIN file_versions v ON v.file_id = f.id AND v.version_no = f.latest_version
            LEFT JOIN folders folder ON folder.id = f.folder_id
            WHERE f.owner_id = :ownerId AND f.trashed_at IS NULL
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

    public Optional<FileInfo> findFile(long ownerId, long fileId) {
        return jdbc.sql(SELECT_FILES + " AND f.id = :fileId")
                .param("ownerId", ownerId)
                .param("fileId", fileId)
                .query(FileInfo.class)
                .optional();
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
    public List<VersionInfo> findVersions(long ownerId, long fileId) {
        return jdbc.sql("""
                SELECT v.version_no AS version, v.size_bytes, v.created_at
                FROM file_versions v
                JOIN files f ON f.id = v.file_id
                WHERE f.id = :fileId AND f.owner_id = :ownerId AND f.trashed_at IS NULL
                ORDER BY v.version_no DESC
                """)
                .param("fileId", fileId)
                .param("ownerId", ownerId)
                .query(VersionInfo.class)
                .list();
    }

    public Optional<StoredVersion> findVersion(long ownerId, long fileId, int version) {
        return jdbc.sql("""
                SELECT v.id AS version_id, f.name AS file_name, v.size_bytes, v.manifest_hash
                FROM file_versions v
                JOIN files f ON f.id = v.file_id
                WHERE f.id = :fileId AND f.owner_id = :ownerId AND f.trashed_at IS NULL
                  AND v.version_no = :version
                """)
                .param("fileId", fileId)
                .param("ownerId", ownerId)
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

    /** Locks the file row, so two saves of the same file run one after the other. */
    public Optional<Integer> lockAndGetLatestVersion(long ownerId, long fileId) {
        return jdbc.sql("""
                SELECT latest_version FROM files
                WHERE id = :fileId AND owner_id = :ownerId AND trashed_at IS NULL
                FOR UPDATE
                """)
                .param("fileId", fileId)
                .param("ownerId", ownerId)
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
