package com.devnotes.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Entity
@Table(name = "note_revisions")
public class NoteRevision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "note_id", nullable = false, updatable = false)
    private Long noteId;

    @Column(name = "revision_number", nullable = false, updatable = false)
    private Long revisionNumber;

    @Column(nullable = false, updatable = false, length = 200)
    private String title;

    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private NoteVisibility visibility;

    @Column(name = "tags_snapshot", nullable = false, updatable = false, length = 1000)
    private String tagsSnapshot;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "edited_by_id", nullable = false, updatable = false)
    private User editedBy;

    @Column(name = "change_summary", updatable = false, length = 255)
    private String changeSummary;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected NoteRevision() {
    }

    public NoteRevision(
            Long noteId,
            Long revisionNumber,
            String title,
            String content,
            NoteVisibility visibility,
            Set<String> tags,
            User editedBy,
            String changeSummary) {
        this.noteId = noteId;
        this.revisionNumber = revisionNumber;
        this.title = title;
        this.content = content;
        this.visibility = visibility;
        this.tagsSnapshot = serializeTags(tags);
        this.editedBy = editedBy;
        this.changeSummary = changeSummary;
        this.createdAt = Instant.now();
    }

    private static String serializeTags(Set<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return "";
        }
        return tags.stream()
                .filter(t -> t != null && !t.isBlank())
                .map(t -> t.trim().toLowerCase())
                .sorted()
                .distinct()
                .collect(Collectors.joining(","));
    }

    public Set<String> getTagsAsSet() {
        if (tagsSnapshot == null || tagsSnapshot.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(tagsSnapshot.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    public Long getId() {
        return id;
    }

    public Long getNoteId() {
        return noteId;
    }

    public Long getRevisionNumber() {
        return revisionNumber;
    }

    public String getTitle() {
        return title;
    }

    public String getContent() {
        return content;
    }

    public NoteVisibility getVisibility() {
        return visibility;
    }

    public String getTagsSnapshot() {
        return tagsSnapshot;
    }

    public User getEditedBy() {
        return editedBy;
    }

    public String getChangeSummary() {
        return changeSummary;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
