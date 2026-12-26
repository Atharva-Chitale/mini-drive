package com.minidrive.file;

/** One version as the server needs it. versionId is the id in the file_versions table. */
public record StoredVersion(long versionId, String fileName, long sizeBytes, String manifestHash) {
}
