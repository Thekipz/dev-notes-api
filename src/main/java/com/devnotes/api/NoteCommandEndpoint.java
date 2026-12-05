package com.devnotes.api;

import com.devnotes.api.dto.CreateNoteRequest;
import com.devnotes.api.dto.NoteResponse;
import com.devnotes.api.dto.UpdateNoteRequest;
import com.devnotes.security.AuthenticatedUser;
import com.devnotes.service.NoteService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notes")
public class NoteCommandEndpoint {

    private final NoteService service;

    public NoteCommandEndpoint(NoteService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<NoteResponse> create(
            @AuthenticationPrincipal Jwt principal,
            @Valid @RequestBody CreateNoteRequest payload) {
        NoteResponse created = service.createNote(AuthenticatedUser.fromJwt(principal), payload);
        return ResponseEntity.created(URI.create("/api/notes/" + created.id()))
                .eTag(String.valueOf(created.version()))
                .body(created);
    }

    @PutMapping("/{noteId}")
    public ResponseEntity<NoteResponse> replace(
            @AuthenticationPrincipal Jwt principal,
            @PathVariable Long noteId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateNoteRequest payload) {
        NoteResponse updated = service.updateNote(AuthenticatedUser.fromJwt(principal), noteId, ifMatch, payload);
        return ResponseEntity.ok()
                .eTag(String.valueOf(updated.version()))
                .body(updated);
    }

    @DeleteMapping("/{noteId}")
    public ResponseEntity<Void> archive(
            @AuthenticationPrincipal Jwt principal,
            @PathVariable Long noteId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        service.softDeleteNote(AuthenticatedUser.fromJwt(principal), noteId, ifMatch);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{noteId}/undelete")
    public ResponseEntity<NoteResponse> restoreArchived(
            @AuthenticationPrincipal Jwt principal,
            @PathVariable Long noteId) {
        NoteResponse active = service.undeleteNote(AuthenticatedUser.fromJwt(principal), noteId);
        return ResponseEntity.ok()
                .eTag(String.valueOf(active.version()))
                .body(active);
    }
}
