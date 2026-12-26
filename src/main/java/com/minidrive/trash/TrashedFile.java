package com.minidrive.trash;

import java.time.OffsetDateTime;

public record TrashedFile(long id, String name, int versions, long sizeBytes, OffsetDateTime trashedAt) {
}
