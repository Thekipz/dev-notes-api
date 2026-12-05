package com.devnotes.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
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
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;
import org.hibernate.annotations.BatchSize;

@Entity
@Table(name = "notes")
public class Note {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NoteVisibility visibility;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "team_id", nullable = false)
    private Team team;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "note_tags", joinColumns = @JoinColumn(name = "note_id"))
    @Column(name = "tag", nullable = false, length = 50)
    @BatchSize(size = 50)
    private Set<String> tags = new TreeSet<>();

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Note() {
    }

    public Note(String title, String content, NoteVisibility visibility, User owner, Team team, Set<String> tags) {
        Instant now = Instant.now();
        this.title = title;
        this.content = content;
        this.visibility = visibility;
        this.owner = owner;
        this.team = team;
        setTags(tags);
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void update(String title, String content, NoteVisibility visibility, Set<String> tags) {
        this.title = title;
        this.content = content;
        this.visibility = visibility;
        setTags(tags);
        this.updatedAt = nextUpdatedAt();
    }

    public void softDelete() {
        Instant next = nextUpdatedAt();
        this.deletedAt = next;
        this.updatedAt = next;
    }

    public void undelete() {
        this.deletedAt = null;
        this.updatedAt = nextUpdatedAt();
    }

    private Instant nextUpdatedAt() {
        // Ensure updatedAt always advances so Hibernate increments @Version even within the same microsecond.
        Instant now = Instant.now();
        return (this.updatedAt != null && !now.isAfter(this.updatedAt))
                ? this.updatedAt.plusNanos(1000)
                : now;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public boolean isOwnedBy(Long userId) {
        return owner.getId().equals(userId);
    }

    public boolean canBeReadBy(Long userId, Long callerTeamId) {
        return switch (visibility) {
            case PUBLIC -> true;
            case TEAM -> team.getId().equals(callerTeamId);
            case PRIVATE -> isOwnedBy(userId);
        };
    }

    public boolean canBeEditedBy(Long userId, Long callerTeamId) {
        return switch (visibility) {
            case PRIVATE -> isOwnedBy(userId);
            case TEAM -> team.getId().equals(callerTeamId);
            case PUBLIC -> isOwnedBy(userId) || team.getId().equals(callerTeamId);
        };
    }

    public Long getId() {
        return id;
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

    public User getOwner() {
        return owner;
    }

    public Team getTeam() {
        return team;
    }

    public Set<String> getTags() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(tags));
    }

    public void setTags(Set<String> newTags) {
        this.tags.clear();
        if (newTags != null) {
            for (String tag : newTags) {
                if (tag != null && !tag.isBlank()) {
                    this.tags.add(tag.trim().toLowerCase());
                }
            }
        }
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }
}
