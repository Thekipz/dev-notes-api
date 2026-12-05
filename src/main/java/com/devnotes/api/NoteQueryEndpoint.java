package com.devnotes.api;

import com.devnotes.api.dto.NoteResponse;
import com.devnotes.domain.NoteVisibility;
import com.devnotes.security.AuthenticatedUser;
import com.devnotes.service.NoteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notes")
@Tag(name = "Notes")
public class NoteQueryEndpoint {

    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NoteService noteService;

    public NoteQueryEndpoint(NoteService noteService) {
        this.noteService = noteService;
    }

    @GetMapping
    @Operation(summary = "Search visible active notes with optional keyword, tag, visibility, and pagination")
    public Page<NoteResponse> findNotes(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "tag", required = false) String tag,
            @RequestParam(name = "visibility", required = false) NoteVisibility visibility,
            @PageableDefault(size = DEFAULT_PAGE_SIZE, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return noteService.searchNotes(AuthenticatedUser.fromJwt(jwt), query, tag, visibility, pageable);
    }

    @GetMapping("/{noteId}")
    @Operation(summary = "Get a single visible active note by ID with its ETag")
    public ResponseEntity<NoteResponse> fetchOne(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long noteId) {
        NoteResponse found = noteService.getNote(AuthenticatedUser.fromJwt(jwt), noteId);
        return ResponseEntity.ok()
                .eTag(String.valueOf(found.version()))
                .body(found);
    }
}
