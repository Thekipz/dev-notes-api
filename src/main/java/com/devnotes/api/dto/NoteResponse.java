package com.devnotes.api.dto;

import com.devnotes.domain.Note;
import com.devnotes.domain.NoteVisibility;
import java.time.Instant;
import java.util.Set;

public record NoteResponse(
        Long id,
        String title,
        String content,
        NoteVisibility visibility,
        Set<String> tags,
        Long ownerId,
        String ownerUsername,
        Long teamId,
        String teamName,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
    public static NoteResponse from(Note note) {
        return new NoteResponse(
                note.getId(),
                note.getTitle(),
                note.getContent(),
                note.getVisibility(),
                note.getTags(),
                note.getOwner().getId(),
                note.getOwner().getUsername(),
                note.getTeam().getId(),
                note.getTeam().getName(),
                note.getVersion(),
                note.getCreatedAt(),
                note.getUpdatedAt()
        );
    }
}
