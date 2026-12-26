package com.minidrive.share;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ShareRequest(@NotBlank @Email @Size(max = 254) String email, boolean canEdit) {
}
