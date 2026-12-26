package com.minidrive.file;

import java.util.List;

public record FileDetails(long id, String name, int latestVersion, List<VersionInfo> versions) {
}
