package com.minidrive.file;

import java.time.OffsetDateTime;

/** A file together with what the current user may do with it. */
public record SharedFile(long id, String name, String ownerEmail, boolean owned, boolean canEdit,
                         int latestVersion, long sizeBytes, OffsetDateTime savedAt) {
}
