package com.devnotes.api.dto;

import com.devnotes.domain.NoteVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record UpdateNoteRequest(
        @NotBlank @Size(max = 200) String title,
        @NotBlank String content,
        @NotNull NoteVisibility visibility,
        @Size(max = 20) Set<@NotBlank @Size(max = 50) @Pattern(regexp = "^[^,]+$", message = "Tags must not contain commas") String> tags,
        @Size(max = 255) String changeSummary
) {
}
