package com.devnotes.api.dto;

public record UserProfileResponse(
        Long id,
        String username,
        String displayName,
        Long teamId,
        String teamName
) {
}
