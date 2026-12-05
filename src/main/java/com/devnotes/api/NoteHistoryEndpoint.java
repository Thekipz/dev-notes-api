package com.devnotes.api;

import com.devnotes.api.dto.NoteResponse;
import com.devnotes.api.dto.NoteRevisionResponse;
import com.devnotes.security.AuthenticatedUser;
import com.devnotes.service.NoteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
@Tag(name = "Note Revisions")
public class NoteHistoryEndpoint {

    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NoteService noteService;

    public NoteHistoryEndpoint(NoteService noteService) {
        this.noteService = noteService;
    }

    @GetMapping
    @Operation(summary = "List paginated revision history for a visible active note")
    public Page<NoteRevisionResponse> history(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long noteId,
            @PageableDefault(size = DEFAULT_PAGE_SIZE, sort = "revisionNumber", direction = Sort.Direction.DESC) Pageable pageable) {
        return noteService.listRevisions(AuthenticatedUser.fromJwt(jwt), noteId, pageable);
    }

    @GetMapping("/{revisionNumber}")
    @Operation(summary = "Fetch a specific revision snapshot for a visible active note")
    public NoteRevisionResponse singleRevision(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long noteId,
            @PathVariable Long revisionNumber) {
        return noteService.getRevision(AuthenticatedUser.fromJwt(jwt), noteId, revisionNumber);
    }

    @PostMapping("/{revisionNumber}/restore")
    @Operation(summary = "Restore a previous revision as a new revision with If-Match optimistic locking")
    public ResponseEntity<NoteResponse> restoreVersion(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long noteId,
            @PathVariable Long revisionNumber,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        NoteResponse updated = noteService.restoreRevision(
                AuthenticatedUser.fromJwt(jwt), noteId, revisionNumber, ifMatch);
        return ResponseEntity.ok()
                .eTag(String.valueOf(updated.version()))
                .body(updated);
    }
}
