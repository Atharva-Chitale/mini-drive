package com.minidrive.folder;

import com.minidrive.file.CompleteRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** parentId is null for a folder at the top. */
public record CreateFolderRequest(
        Long parentId,
        @NotBlank @Size(max = 255) @Pattern(regexp = CompleteRequest.NAME_PATTERN) String name) {
}
