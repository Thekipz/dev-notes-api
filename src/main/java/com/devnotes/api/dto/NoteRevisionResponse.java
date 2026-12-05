package com.devnotes.api.dto;

import com.devnotes.domain.NoteRevision;
import com.devnotes.domain.NoteVisibility;
import java.time.Instant;
import java.util.Set;

public record NoteRevisionResponse(
        Long id,
        Long noteId,
        Long revisionNumber,
        String title,
        String content,
        NoteVisibility visibility,
        Set<String> tags,
        Long editedById,
        String editedByUsername,
        String changeSummary,
        Instant createdAt
) {
    public static NoteRevisionResponse from(NoteRevision revision) {
        return new NoteRevisionResponse(
                revision.getId(),
                revision.getNoteId(),
                revision.getRevisionNumber(),
                revision.getTitle(),
                revision.getContent(),
                revision.getVisibility(),
                revision.getTagsAsSet(),
                revision.getEditedBy().getId(),
                revision.getEditedBy().getUsername(),
                revision.getChangeSummary(),
                revision.getCreatedAt()
        );
    }
}
