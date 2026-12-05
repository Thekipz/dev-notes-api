package com.devnotes.service;

import com.devnotes.api.dto.CreateNoteRequest;
import com.devnotes.api.dto.NoteResponse;
import com.devnotes.api.dto.NoteRevisionResponse;
import com.devnotes.api.dto.UpdateNoteRequest;
import com.devnotes.domain.Note;
import com.devnotes.domain.NoteRevision;
import com.devnotes.domain.NoteVisibility;
import com.devnotes.domain.User;
import com.devnotes.exception.ForbiddenOperationException;
import com.devnotes.exception.PreconditionFailedException;
import com.devnotes.exception.PreconditionRequiredException;
import com.devnotes.exception.ResourceNotFoundException;
import com.devnotes.repository.NoteRepository;
import com.devnotes.repository.NoteRevisionRepository;
import com.devnotes.repository.NoteSpecifications;
import com.devnotes.repository.UserRepository;
import com.devnotes.security.AuthenticatedUser;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoteService {

    private final NoteRepository noteRepository;
    private final NoteRevisionRepository revisionRepository;
    private final UserRepository userRepository;

    public NoteService(
            NoteRepository noteRepository,
            NoteRevisionRepository revisionRepository,
            UserRepository userRepository) {
        this.noteRepository = noteRepository;
        this.revisionRepository = revisionRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public NoteResponse createNote(AuthenticatedUser caller, CreateNoteRequest request) {
        User owner = loadUser(caller.userId());
        Note note = new Note(
                request.title().trim(),
                request.content(),
                request.visibility(),
                owner,
                owner.getTeam(),
                request.tags());
        Note saved = noteRepository.saveAndFlush(note);

        String summary = (request.changeSummary() == null || request.changeSummary().isBlank())
                ? "Initial revision"
                : request.changeSummary().trim();
        appendRevision(saved, owner, summary);

        return NoteResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public Page<NoteResponse> searchNotes(
            AuthenticatedUser caller,
            String keyword,
            String tag,
            NoteVisibility visibility,
            Pageable pageable) {
        return noteRepository.findAll(
                        NoteSpecifications.visibleActiveNotes(
                                caller.userId(),
                                caller.teamId(),
                                keyword,
                                tag,
                                visibility),
                        pageable)
                .map(NoteResponse::from);
    }

    @Transactional(readOnly = true)
    public NoteResponse getNote(AuthenticatedUser caller, Long noteId) {
        Note note = loadReadableActiveNote(caller, noteId);
        return NoteResponse.from(note);
    }

    @Transactional
    public NoteResponse updateNote(
            AuthenticatedUser caller,
            Long noteId,
            String ifMatchHeader,
            UpdateNoteRequest request) {
        Note note = loadReadableActiveNote(caller, noteId);
        if (!note.canBeEditedBy(caller.userId(), caller.teamId())) {
            throw new ForbiddenOperationException("You do not have permission to edit note " + noteId);
        }
        // Only the owner may change visibility so a teammate cannot lock out the owner.
        if (note.getVisibility() != request.visibility() && !note.isOwnedBy(caller.userId())) {
            throw new ForbiddenOperationException("Only the note owner can change visibility");
        }

        verifyIfMatch(ifMatchHeader, note.getVersion());

        User editor = loadUser(caller.userId());
        note.update(request.title().trim(), request.content(), request.visibility(), request.tags());
        Note saved = noteRepository.saveAndFlush(note);

        String summary = (request.changeSummary() == null || request.changeSummary().isBlank())
                ? "Updated note"
                : request.changeSummary().trim();
        appendRevision(saved, editor, summary);

        return NoteResponse.from(saved);
    }

    @Transactional
    public void softDeleteNote(AuthenticatedUser caller, Long noteId, String ifMatchHeader) {
        Note note = loadReadableActiveNote(caller, noteId);
        if (!note.isOwnedBy(caller.userId())) {
            throw new ForbiddenOperationException("Only the note owner can delete note " + noteId);
        }
        if (ifMatchHeader != null && !ifMatchHeader.isBlank()) {
            verifyIfMatch(ifMatchHeader, note.getVersion());
        }
        note.softDelete();
        noteRepository.saveAndFlush(note);
    }

    @Transactional
    public NoteResponse undeleteNote(AuthenticatedUser caller, Long noteId) {
        Note note = noteRepository.findById(noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Note " + noteId + " not found"));
        // Hide existence of notes the caller does not own.
        if (!note.isOwnedBy(caller.userId())) {
            throw new ResourceNotFoundException("Note " + noteId + " not found");
        }
        if (!note.isDeleted()) {
            return NoteResponse.from(note);
        }
        note.undelete();
        Note saved = noteRepository.saveAndFlush(note);
        return NoteResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public Page<NoteRevisionResponse> listRevisions(AuthenticatedUser caller, Long noteId, Pageable pageable) {
        loadReadableActiveNote(caller, noteId);
        return revisionRepository.findByNoteIdOrderByRevisionNumberDesc(noteId, pageable)
                .map(NoteRevisionResponse::from);
    }

    @Transactional(readOnly = true)
    public NoteRevisionResponse getRevision(AuthenticatedUser caller, Long noteId, Long revisionNumber) {
        loadReadableActiveNote(caller, noteId);
        NoteRevision revision = revisionRepository.findByNoteIdAndRevisionNumber(noteId, revisionNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Revision " + revisionNumber + " not found for note " + noteId));
        return NoteRevisionResponse.from(revision);
    }

    @Transactional
    public NoteResponse restoreRevision(
            AuthenticatedUser caller,
            Long noteId,
            Long revisionNumber,
            String ifMatchHeader) {
        Note note = loadReadableActiveNote(caller, noteId);
        if (!note.canBeEditedBy(caller.userId(), caller.teamId())) {
            throw new ForbiddenOperationException("You do not have permission to restore note " + noteId);
        }
        NoteRevision target = revisionRepository.findByNoteIdAndRevisionNumber(noteId, revisionNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Revision " + revisionNumber + " not found for note " + noteId));

        if (note.getVisibility() != target.getVisibility() && !note.isOwnedBy(caller.userId())) {
            throw new ForbiddenOperationException(
                    "Only the note owner can restore a revision that changes visibility");
        }

        verifyIfMatch(ifMatchHeader, note.getVersion());

        User editor = loadUser(caller.userId());
        Set<String> restoredTags = target.getTagsAsSet();
        note.update(target.getTitle(), target.getContent(), target.getVisibility(), restoredTags);
        Note saved = noteRepository.saveAndFlush(note);

        appendRevision(saved, editor, "Restored from revision " + revisionNumber);
        return NoteResponse.from(saved);
    }

    private Note loadReadableActiveNote(AuthenticatedUser caller, Long noteId) {
        Note note = noteRepository.findByIdAndDeletedAtIsNull(noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Note " + noteId + " not found"));
        // Return 404 rather than 403 for unreadable notes to avoid leaking existence.
        if (!note.canBeReadBy(caller.userId(), caller.teamId())) {
            throw new ResourceNotFoundException("Note " + noteId + " not found");
        }
        return note;
    }

    private User loadUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User " + userId + " not found"));
    }

    private void appendRevision(Note note, User editor, String summary) {
        long nextRevisionNumber = revisionRepository.findMaxRevisionNumber(note.getId()) + 1;
        NoteRevision revision = new NoteRevision(
                note.getId(),
                nextRevisionNumber,
                note.getTitle(),
                note.getContent(),
                note.getVisibility(),
                note.getTags(),
                editor,
                summary);
        revisionRepository.save(revision);
    }

    private void verifyIfMatch(String ifMatchHeader, Long currentVersion) {
        if (ifMatchHeader == null || ifMatchHeader.isBlank()) {
            throw new PreconditionRequiredException("If-Match header with current ETag is required");
        }
        String trimmed = ifMatchHeader.trim();
        if ("*".equals(trimmed)) {
            return;
        }
        if (trimmed.startsWith("W/")) {
            trimmed = trimmed.substring(2).trim();
        }
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1);
        }
        try {
            long expectedVersion = Long.parseLong(trimmed);
            if (!currentVersion.equals(expectedVersion)) {
                throw new PreconditionFailedException(
                        "ETag mismatch: expected version " + expectedVersion + " but current is " + currentVersion);
            }
        } catch (NumberFormatException ex) {
            throw new PreconditionFailedException("Invalid If-Match ETag format: " + ifMatchHeader);
        }
    }
}
