package com.devnotes.api;

import com.devnotes.api.dto.NoteResponse;
import com.devnotes.domain.NoteVisibility;
import com.devnotes.security.AuthenticatedUser;
import com.devnotes.service.NoteService;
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
public class NoteQueryEndpoint {

    private final NoteService service;

    public NoteQueryEndpoint(NoteService service) {
        this.service = service;
    }

    @GetMapping
    public Page<NoteResponse> findNotes(
            @AuthenticationPrincipal Jwt principal,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "tag", required = false) String tag,
            @RequestParam(name = "visibility", required = false) NoteVisibility visibility,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.searchNotes(AuthenticatedUser.fromJwt(principal), query, tag, visibility, pageable);
    }

    @GetMapping("/{noteId}")
    public ResponseEntity<NoteResponse> fetchOne(
            @AuthenticationPrincipal Jwt principal,
            @PathVariable Long noteId) {
        NoteResponse found = service.getNote(AuthenticatedUser.fromJwt(principal), noteId);
        return ResponseEntity.ok()
                .eTag(String.valueOf(found.version()))
                .body(found);
    }
}
