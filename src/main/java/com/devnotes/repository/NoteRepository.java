package com.devnotes.repository;

import com.devnotes.domain.Note;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface NoteRepository extends JpaRepository<Note, Long>, JpaSpecificationExecutor<Note> {
    Optional<Note> findByIdAndDeletedAtIsNull(Long id);
}
