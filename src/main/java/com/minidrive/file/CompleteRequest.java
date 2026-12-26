package com.minidrive.file;

import java.util.List;

import com.minidrive.chunk.Sha256;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * fileId is null for a new file.
 * folderId says where to put a new file. It is null for the top.
 * baseVersion is the version the user started from. It is 0 for a new file.
 */
public record CompleteRequest(
        Long fileId,
        Long folderId,
        int baseVersion,

        @NotBlank @Size(max = 255) @Pattern(regexp = NAME_PATTERN)
        String name,

        @NotNull @Size(max = 1000)
        List<@NotNull @Pattern(regexp = Sha256.PATTERN) String> hashes) {

    /** No slashes and no control characters. */
    public static final String NAME_PATTERN = "[^/\\\\\\p{Cntrl}]*";
}
