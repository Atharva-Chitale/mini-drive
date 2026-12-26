package com.minidrive.file;

import java.util.List;

import com.minidrive.folder.FolderInfo;

/** What the My files page shows. The path goes from the top folder down to the open one. */
public record FolderContents(List<FolderInfo> path, List<FolderInfo> folders, List<FileInfo> files) {
}
