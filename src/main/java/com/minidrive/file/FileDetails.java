package com.minidrive.file;

import java.util.List;

/** owned and canEdit tell the page which buttons to show. The server still checks every request. */
public record FileDetails(long id, String name, String ownerEmail, boolean owned, boolean canEdit,
                          int latestVersion, List<VersionInfo> versions) {
}
