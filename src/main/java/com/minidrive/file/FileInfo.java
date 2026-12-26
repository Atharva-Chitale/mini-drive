package com.minidrive.file;

import java.time.OffsetDateTime;

/** folderName is null for a file at the top. */
public record FileInfo(long id, String name, String folderName, int latestVersion,
                       long sizeBytes, OffsetDateTime savedAt) {
}
