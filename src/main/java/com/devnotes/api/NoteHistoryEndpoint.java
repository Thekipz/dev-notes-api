package com.devnotes.api;

import com.devnotes.api.dto.NoteResponse;
import com.devnotes.api.dto.NoteRevisionResponse;
import com.devnotes.security.AuthenticatedUser;
import com.devnotes.service.NoteService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notes/{noteId}/revisions")
public class NoteHistoryEndpoint {

    private final NoteService notes;

    public NoteHistoryEndpoint(NoteService notes) {
        this.notes = notes;
    }

    @GetMapping
    public Page<NoteRevisionResponse> history(
            @AuthenticationPrincipal Jwt principal,
            @PathVariable Long noteId,
            @PageableDefault(size = 20) Pageable pageRequest) {
        return notes.listRevisions(AuthenticatedUser.fromJwt(principal), noteId, pageRequest);
    }

    @GetMapping("/{revisionNumber}")
    public NoteRevisionResponse singleRevision(
            @AuthenticationPrincipal Jwt principal,
            @PathVariable Long noteId,
            @PathVariable Long revisionNumber) {
        return notes.getRevision(AuthenticatedUser.fromJwt(principal), noteId, revisionNumber);
    }

    @PostMapping("/{revisionNumber}/restore")
    public ResponseEntity<NoteResponse> restoreVersion(
            @AuthenticationPrincipal Jwt principal,
            @PathVariable Long noteId,
            @PathVariable Long revisionNumber,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        NoteResponse updated = notes.restoreRevision(
                AuthenticatedUser.fromJwt(principal), noteId, revisionNumber, ifMatch);
        return ResponseEntity.ok()
                .eTag(String.valueOf(updated.version()))
                .body(updated);
    }
}
