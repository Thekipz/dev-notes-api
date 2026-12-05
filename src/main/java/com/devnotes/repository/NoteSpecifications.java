package com.devnotes.repository;

import com.devnotes.domain.Note;
import com.devnotes.domain.NoteVisibility;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

public final class NoteSpecifications {

    private NoteSpecifications() {
    }

    public static Specification<Note> visibleActiveNotes(
            Long userId,
            Long teamId,
            String keyword,
            String tag,
            NoteVisibility visibilityFilter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Always exclude soft-deleted notes from active queries
            predicates.add(cb.isNull(root.get("deletedAt")));

            // Cross-team visibility boundary:
            // PUBLIC -> any authenticated user
            // TEAM   -> members of note.team
            // PRIVATE -> note.owner only
            Predicate isPublic = cb.equal(root.get("visibility"), NoteVisibility.PUBLIC);
            Predicate isSameTeam = cb.and(
                    cb.equal(root.get("visibility"), NoteVisibility.TEAM),
                    cb.equal(root.get("team").get("id"), teamId));
            Predicate isOwnerPrivate = cb.and(
                    cb.equal(root.get("visibility"), NoteVisibility.PRIVATE),
                    cb.equal(root.get("owner").get("id"), userId));
            predicates.add(cb.or(isPublic, isSameTeam, isOwnerPrivate));

            if (visibilityFilter != null) {
                predicates.add(cb.equal(root.get("visibility"), visibilityFilter));
            }

            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + escapeLike(keyword.trim().toLowerCase()) + "%";
                Predicate titleMatch = cb.like(cb.lower(root.get("title")), pattern, '\\');
                Predicate contentMatch = cb.like(cb.lower(root.get("content")), pattern, '\\');
                predicates.add(cb.or(titleMatch, contentMatch));
            }

            if (tag != null && !tag.isBlank()) {
                Join<Note, String> tagsJoin = root.join("tags");
                predicates.add(cb.equal(tagsJoin, tag.trim().toLowerCase()));
                if (query != null) {
                    query.distinct(true);
                }
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escapeLike(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
