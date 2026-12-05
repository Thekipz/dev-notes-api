package com.devnotes.api;

import com.devnotes.api.dto.CreateNoteRequest;
import com.devnotes.api.dto.NoteResponse;
import com.devnotes.api.dto.UpdateNoteRequest;
import com.devnotes.security.AuthenticatedUser;
import com.devnotes.service.NoteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notes")
@Tag(name = "Notes")
public class NoteCommandEndpoint {

    private static final String NOTES_BASE_PATH = "/api/notes/";

    private final NoteService noteService;

    public NoteCommandEndpoint(NoteService noteService) {
        this.noteService = noteService;
    }

    @PostMapping
    @Operation(summary = "Create a new note")
    public ResponseEntity<NoteResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateNoteRequest payload) {
        NoteResponse created = noteService.createNote(AuthenticatedUser.fromJwt(jwt), payload);
        return ResponseEntity.created(URI.create(NOTES_BASE_PATH + created.id()))
                .eTag(String.valueOf(created.version()))
                .body(created);
    }

    @PutMapping("/{noteId}")
    @Operation(summary = "Update an existing note with If-Match optimistic locking")
    public ResponseEntity<NoteResponse> replace(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long noteId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateNoteRequest payload) {
        NoteResponse updated = noteService.updateNote(AuthenticatedUser.fromJwt(jwt), noteId, ifMatch, payload);
        return ResponseEntity.ok()
                .eTag(String.valueOf(updated.version()))
                .body(updated);
    }

    @DeleteMapping("/{noteId}")
    @Operation(summary = "Soft-delete an owned note")
    public ResponseEntity<Void> archive(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long noteId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        noteService.softDeleteNote(AuthenticatedUser.fromJwt(jwt), noteId, ifMatch);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{noteId}/undelete")
    @Operation(summary = "Restore a soft-deleted owned note")
    public ResponseEntity<NoteResponse> restoreArchived(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long noteId) {
        NoteResponse active = noteService.undeleteNote(AuthenticatedUser.fromJwt(jwt), noteId);
        return ResponseEntity.ok()
                .eTag(String.valueOf(active.version()))
                .body(active);
    }
}
