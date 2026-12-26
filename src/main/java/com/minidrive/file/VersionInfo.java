package com.minidrive.file;

import java.time.OffsetDateTime;

/** savedBy is null if that account does not exist any more. */
public record VersionInfo(int version, long sizeBytes, OffsetDateTime createdAt, String savedBy) {
}
