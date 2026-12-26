package com.minidrive.chunk;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** fileId is null for a new file. */
public record CheckRequest(
        Long fileId,

        @NotNull @Size(max = 1000)
        List<@NotNull @Pattern(regexp = Sha256.PATTERN) String> hashes) {
}
