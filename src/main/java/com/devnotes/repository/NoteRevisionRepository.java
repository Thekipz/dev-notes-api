package com.devnotes.repository;

import com.devnotes.domain.NoteRevision;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NoteRevisionRepository extends JpaRepository<NoteRevision, Long> {

    Page<NoteRevision> findByNoteIdOrderByRevisionNumberDesc(Long noteId, Pageable pageable);

    Optional<NoteRevision> findByNoteIdAndRevisionNumber(Long noteId, Long revisionNumber);

    @Query("SELECT COALESCE(MAX(r.revisionNumber), 0) FROM NoteRevision r WHERE r.noteId = :noteId")
    long findMaxRevisionNumber(@Param("noteId") Long noteId);
}
