package com.minidrive.file;

import java.time.OffsetDateTime;

public record VersionInfo(int version, long sizeBytes, OffsetDateTime createdAt) {
}
