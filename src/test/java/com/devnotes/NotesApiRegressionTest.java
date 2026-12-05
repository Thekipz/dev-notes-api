package com.devnotes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.devnotes.api.ApiErrorAdvice;
import com.devnotes.domain.Note;
import com.devnotes.security.JwtProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest
@AutoConfigureMockMvc
class NotesApiRegressionTest {

    private static final String DEMO_PASSWORD = "password123";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private JwtProperties jwtProperties;

    @Autowired
    private ApiErrorAdvice apiErrorAdvice;

    private final List<CreatedNote> createdNotes = new ArrayList<>();

    private record CreatedNote(long id, String ownerToken) {
    }

    @AfterEach
    void cleanUpCreatedNotes() throws Exception {
        for (CreatedNote note : createdNotes) {
            mvc.perform(delete("/api/notes/" + note.id())
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + note.ownerToken()))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(204, 404));
        }
        createdNotes.clear();
    }

    private String loginAs(String username) throws Exception {
        String body = json.writeValueAsString(Map.of("username", username, "password", DEMO_PASSWORD));
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private JsonNode createNote(
            String token,
            String title,
            String content,
            String visibility,
            List<String> tags,
            String changeSummary) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("content", content);
        payload.put("visibility", visibility);
        payload.put("tags", tags);
        if (changeSummary != null) {
            payload.put("changeSummary", changeSummary);
        }

        MvcResult result = mvc.perform(post("/api/notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode created = json.readTree(result.getResponse().getContentAsString());
        createdNotes.add(new CreatedNote(created.get("id").asLong(), token));
        return created;
    }

    private String notePayload(String title, String content, String visibility, List<String> tags, String changeSummary)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("content", content);
        payload.put("visibility", visibility);
        payload.put("tags", tags);
        if (changeSummary != null) {
            payload.put("changeSummary", changeSummary);
        }
        return json.writeValueAsString(payload);
    }

    private String encodeCustomJwt(
            String issuer,
            Instant issuedAt,
            Instant expiresAt,
            String subject,
            Map<String, Object> customClaims) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuedAt(issuedAt);
        if (expiresAt != null) {
            claims.expiresAt(expiresAt);
        }
        if (issuer != null) {
            claims.issuer(issuer);
        }
        if (subject != null) {
            claims.subject(subject);
        }
        customClaims.forEach(claims::claim);
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    private List<String> fixedLengthTags(String prefix, int count, int length) {
        List<String> tags = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String base = String.format("%s-%02d-", prefix, i);
            tags.add(base + "x".repeat(length - base.length()));
        }
        return tags;
    }

    @Test
    void maxLengthAndMaxCountTagsSucceedAcrossCreateUpdateAndRestore() throws Exception {
        String aliceToken = loginAs("alice");
        List<String> initialTags = fixedLengthTags("t1", 20, 50);
        List<String> updatedTags = fixedLengthTags("t2", 20, 50);

        JsonNode created = createNote(
                aliceToken,
                "Max Tag Snapshot " + UUID.randomUUID(),
                "Testing 20x50 tags snapshot storage",
                "PRIVATE",
                initialTags,
                "Initial 20 tags");
        long noteId = created.get("id").asLong();
        assertThat(created.get("tags")).hasSize(20);

        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload("Updated Max Tag Snapshot", "Body v2", "PRIVATE", updatedTags, "Updated 20 tags")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"1\""))
                .andExpect(jsonPath("$.tags.length()").value(20));

        mvc.perform(post("/api/notes/" + noteId + "/revisions/1/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"1\""))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"2\""))
                .andExpect(jsonPath("$.tags.length()").value(20));

        mvc.perform(get("/api/notes/" + noteId + "/revisions/3")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags.length()").value(20));
    }

    @Test
    void commaInTagIsRejectedWithValidationProblemDetail() throws Exception {
        String aliceToken = loginAs("alice");

        mvc.perform(post("/api/notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload("Comma Tag Create", "Body", "PRIVATE", List.of("valid", "bad,tag"), null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Failed"))
                .andExpect(jsonPath("$.detail").value("One or more fields are invalid"))
                .andExpect(jsonPath("$.errors").isMap());

        JsonNode created = createNote(
                aliceToken,
                "Comma Tag Update Target " + UUID.randomUUID(),
                "Body",
                "PRIVATE",
                List.of("clean"),
                null);
        long noteId = created.get("id").asLong();

        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload("Comma Tag Update", "Body", "PRIVATE", List.of("a,b"), null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Failed"))
                .andExpect(jsonPath("$.errors").isMap());
    }

    @Test
    void rejectsExpiredWrongIssuerTamperedAndMalformedClaimJwts() throws Exception {
        Instant now = Instant.now();
        String issuer = jwtProperties.issuer();
        Map<String, Object> validClaims = Map.of("uid", 1L, "dname", "Alice Chen", "tid", 1L, "tname", "platform");

        String expiredJwt = encodeCustomJwt(issuer, now.minusSeconds(120), now.minusSeconds(60), "alice", validClaims);
        String missingExpJwt = encodeCustomJwt(issuer, now, null, "alice", validClaims);
        String wrongIssuerJwt = encodeCustomJwt("untrusted-issuer", now, now.plusSeconds(300), "alice", validClaims);
        String missingIssuerJwt = encodeCustomJwt(null, now, now.plusSeconds(300), "alice", validClaims);
        String missingUidJwt = encodeCustomJwt(issuer, now, now.plusSeconds(300), "alice", Map.of("tid", 1L));
        String missingTidJwt = encodeCustomJwt(issuer, now, now.plusSeconds(300), "alice", Map.of("uid", 1L));
        String nonNumericUidJwt = encodeCustomJwt(
                issuer, now, now.plusSeconds(300), "alice", Map.of("uid", "not-a-number", "tid", 1L));
        String fractionalUidJwt = encodeCustomJwt(
                issuer, now, now.plusSeconds(300), "alice", Map.of("uid", 1.5, "tid", 1L));
        String zeroUidJwt = encodeCustomJwt(
                issuer, now, now.plusSeconds(300), "alice", Map.of("uid", 0L, "tid", 1L));
        String blankSubjectJwt = encodeCustomJwt(issuer, now, now.plusSeconds(300), "   ", validClaims);

        String validJwt = loginAs("alice");
        char last = validJwt.charAt(validJwt.length() - 1);
        String tamperedJwt = validJwt.substring(0, validJwt.length() - 1) + (last == 'A' ? 'B' : 'A');

        for (String badToken : List.of(
                expiredJwt,
                missingExpJwt,
                wrongIssuerJwt,
                missingIssuerJwt,
                tamperedJwt,
                missingUidJwt,
                missingTidJwt,
                nonNumericUidJwt,
                fractionalUidJwt,
                zeroUidJwt,
                blankSubjectJwt)) {
            mvc.perform(get("/api/notes")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + badToken))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void keywordSearchEscapesSqlLikeWildcards() throws Exception {
        String aliceToken = loginAs("alice");
        String marker = UUID.randomUUID().toString();

        JsonNode wildcardNote = createNote(
                aliceToken,
                "Metrics 100% ready " + marker,
                "Enable snake_case_flag and escape\\path on worker",
                "PRIVATE",
                List.of("metrics"),
                null);
        JsonNode plainNote = createNote(
                aliceToken,
                "Plain baseline note " + marker,
                "Standard configuration without special tokens",
                "PRIVATE",
                List.of("plain"),
                null);

        long wildcardId = wildcardNote.get("id").asLong();
        long plainId = plainNote.get("id").asLong();

        MvcResult percentSearch = mvc.perform(get("/api/notes")
                        .param("q", "%")
                        .param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andReturn();

        List<Long> percentIds = extractNoteIds(percentSearch);
        assertThat(percentIds).contains(wildcardId).doesNotContain(plainId, 1L, 2L, 3L);

        MvcResult underscoreSearch = mvc.perform(get("/api/notes")
                        .param("q", "_")
                        .param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andReturn();

        List<Long> underscoreIds = extractNoteIds(underscoreSearch);
        assertThat(underscoreIds).contains(wildcardId).doesNotContain(plainId, 2L, 3L);

        MvcResult backslashSearch = mvc.perform(get("/api/notes")
                        .param("q", "\\")
                        .param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andReturn();

        List<Long> backslashIds = extractNoteIds(backslashSearch);
        assertThat(backslashIds).contains(wildcardId).doesNotContain(plainId, 3L);
    }

    @Test
    void invalidAndDisallowedSortParametersReturnBadRequestAndRevisionsSupportAscSort() throws Exception {
        String aliceToken = loginAs("alice");

        mvc.perform(get("/api/notes")
                        .param("sort", "nonExistent")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"));

        mvc.perform(get("/api/notes")
                        .param("sort", "owner.passwordHash")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"));

        mvc.perform(get("/api/notes")
                        .param("sort", "updatedAt,invalidDir")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/notes")
                        .param("sort", "")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk());

        mvc.perform(get("/api/notes")
                        .param("page", "-1")
                        .param("size", "5000")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.size").value(100));

        JsonNode created = createNote(
                aliceToken,
                "Revision Sort Target " + UUID.randomUUID(),
                "Body v1",
                "PRIVATE",
                List.of("sorting"),
                "v1");
        long noteId = created.get("id").asLong();

        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload("Revision Sort Target", "Body v2", "PRIVATE", List.of("sorting"), "v2")))
                .andExpect(status().isOk());

        mvc.perform(get("/api/notes/" + noteId + "/revisions")
                        .param("sort", "nonExistent")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"));

        mvc.perform(get("/api/notes/" + noteId + "/revisions")
                        .param("sort", "editedBy.passwordHash")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"));

        mvc.perform(get("/api/notes/" + noteId + "/revisions")
                        .param("sort", "revisionNumber,asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].revisionNumber").value(1))
                .andExpect(jsonPath("$.content[1].revisionNumber").value(2));

        mvc.perform(get("/api/notes/" + noteId + "/revisions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].revisionNumber").value(2))
                .andExpect(jsonPath("$.content[1].revisionNumber").value(1));
    }

    @Test
    void visibilityFilterStrictlyScopesPrivateAndTeamNotes() throws Exception {
        String bobToken = loginAs("bob");
        JsonNode bobPrivate = createNote(
                bobToken,
                "Bob Private " + UUID.randomUUID(),
                "Only visible to Bob",
                "PRIVATE",
                List.of("scope"),
                null);
        long bobPrivateId = bobPrivate.get("id").asLong();

        MvcResult privateResult = mvc.perform(get("/api/notes")
                        .param("visibility", "PRIVATE")
                        .param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andReturn();

        List<Long> privateIds = extractNoteIds(privateResult);
        assertThat(privateIds).contains(bobPrivateId).doesNotContain(1L, 2L, 3L, 4L);

        MvcResult teamResult = mvc.perform(get("/api/notes")
                        .param("visibility", "TEAM")
                        .param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andReturn();

        List<Long> teamIds = extractNoteIds(teamResult);
        assertThat(teamIds).contains(2L).doesNotContain(1L, 3L, 4L, bobPrivateId);
    }

    @Test
    void ifMatchRejectsWeakBlankAndStaleEtagsAcrossPutDeleteAndRestore() throws Exception {
        String aliceToken = loginAs("alice");
        JsonNode created = createNote(
                aliceToken,
                "ETag Validation " + UUID.randomUUID(),
                "Initial content",
                "PRIVATE",
                List.of("etag"),
                null);
        long noteId = created.get("id").asLong();
        String updateBody = notePayload("ETag Validation v2", "Updated content", "PRIVATE", List.of("etag"), null);

        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "W/\"0\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.title").value("Precondition Failed"));

        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.title").value("Precondition Required"));

        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"not-a-version\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isPreconditionFailed());

        mvc.perform(post("/api/notes/" + noteId + "/revisions/1/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.title").value("Precondition Required"));

        mvc.perform(post("/api/notes/" + noteId + "/revisions/1/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "W/\"0\""))
                .andExpect(status().isPreconditionFailed());

        mvc.perform(post("/api/notes/" + noteId + "/revisions/1/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"99\""))
                .andExpect(status().isPreconditionFailed());

        mvc.perform(delete("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, ""))
                .andExpect(status().isPreconditionFailed());

        mvc.perform(delete("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "W/\"0\""))
                .andExpect(status().isPreconditionFailed());

        mvc.perform(delete("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"99\""))
                .andExpect(status().isPreconditionFailed());

        mvc.perform(delete("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\""))
                .andExpect(status().isNoContent());
    }

    @Test
    void ifMatchSupportsWildcardAndListsAndRejectsUnquotedTags() throws Exception {
        String aliceToken = loginAs("alice");
        JsonNode created = createNote(
                aliceToken,
                "RFC 9110 If-Match " + UUID.randomUUID(),
                "Initial body",
                "PRIVATE",
                List.of("rfc9110"),
                null);
        long noteId = created.get("id").asLong();

        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "0")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload("RFC 9110 Unquoted", "Should fail", "PRIVATE", List.of("rfc9110"), null)))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.title").value("Precondition Failed"));

        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\", \"99\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload("RFC 9110 List", "Matched list", "PRIVATE", List.of("rfc9110"), null)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"1\""));

        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "*")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload("RFC 9110 Wildcard", "Matched star", "PRIVATE", List.of("rfc9110"), null)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"2\""));
    }

    @Test
    void restoreEnforcesVisibilityChangeAndTeamOwnershipRules() throws Exception {
        String aliceToken = loginAs("alice");
        String bobToken = loginAs("bob");
        String carolToken = loginAs("carol");

        JsonNode privateThenTeam = createNote(
                aliceToken,
                "Restore Visibility Guard " + UUID.randomUUID(),
                "Started private",
                "PRIVATE",
                List.of("authz"),
                null);
        long teamNoteId = privateThenTeam.get("id").asLong();

        mvc.perform(put("/api/notes/" + teamNoteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload("Restore Visibility Guard", "Now team visible", "TEAM", List.of("authz"), null)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"1\""));

        // Bob (same team) cannot restore rev 1 because it changes visibility back to PRIVATE
        mvc.perform(post("/api/notes/" + teamNoteId + "/revisions/1/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                        .header(HttpHeaders.IF_MATCH, "\"1\""))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Forbidden"));

        JsonNode publicNote = createNote(
                aliceToken,
                "Restore Public Guard " + UUID.randomUUID(),
                "Public v1",
                "PUBLIC",
                List.of("public"),
                null);
        long publicNoteId = publicNote.get("id").asLong();

        mvc.perform(put("/api/notes/" + publicNoteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload("Restore Public Guard", "Public v2", "PUBLIC", List.of("public"), null)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"1\""));

        // Carol (other team) cannot restore Alice's PUBLIC note
        mvc.perform(post("/api/notes/" + publicNoteId + "/revisions/1/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + carolToken)
                        .header(HttpHeaders.IF_MATCH, "\"1\""))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Forbidden"));
    }

    @Test
    void committedTransactionsCollideOnOptimisticLockAndSameContentPutBumpsEtag() throws Exception {
        String aliceToken = loginAs("alice");
        String bobToken = loginAs("bob");

        String title = "Optimistic Lock Real TX " + UUID.randomUUID();
        String content = "Exact same content";
        List<String> tags = List.of("concurrency");

        JsonNode created = createNote(aliceToken, title, content, "TEAM", tags, "Initial");
        long noteId = created.get("id").asLong();

        // Both callers fetch the committed note and observe ETag "0"
        String aliceEtag = mvc.perform(get("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.ETAG);
        String bobEtag = mvc.perform(get("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.ETAG);
        assertThat(aliceEtag).isEqualTo("\"0\"");
        assertThat(bobEtag).isEqualTo("\"0\"");

        // Identical-content PUT in committed TX still bumps @Version / ETag (0 -> 1)
        String identicalPayload = notePayload(title, content, "TEAM", tags, "Same content touch");
        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, aliceEtag)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(identicalPayload))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"1\""));

        // Interleaved caller using previously fetched ETag "0" fails across real committed transactions
        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                        .header(HttpHeaders.IF_MATCH, bobEtag)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload(title, "Bob stale write", "TEAM", tags, "Stale")))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.title").value("Precondition Failed"));

        // Re-fetching latest ETag ("1") allows Bob's next committed update to succeed ("2")
        String refreshedEtag = mvc.perform(get("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.ETAG);
        assertThat(refreshedEtag).isEqualTo("\"1\"");

        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                        .header(HttpHeaders.IF_MATCH, refreshedEtag)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(notePayload(title, "Bob refreshed write", "TEAM", tags, "Refreshed")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"2\""));
    }

    @Test
    void concurrentPutRaceAndOptimisticLockAdviceReturnPreconditionFailed() throws Exception {
        String aliceToken = loginAs("alice");
        String bobToken = loginAs("bob");
        String title = "Concurrent Put Race " + UUID.randomUUID();

        JsonNode created = createNote(aliceToken, title, "Initial race body", "TEAM", List.of("race"), "Init");
        long noteId = created.get("id").asLong();

        record PutOutcome(int status, String etag) {
        }

        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<PutOutcome> f1 = pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                MvcResult res = mvc.perform(put("/api/notes/" + noteId)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                                .header(HttpHeaders.IF_MATCH, "\"0\"")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(notePayload(title, "Alice wins", "TEAM", List.of("race"), "Alice")))
                        .andReturn();
                return new PutOutcome(res.getResponse().getStatus(), res.getResponse().getHeader(HttpHeaders.ETAG));
            });

            Future<PutOutcome> f2 = pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                MvcResult res = mvc.perform(put("/api/notes/" + noteId)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                                .header(HttpHeaders.IF_MATCH, "\"0\"")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(notePayload(title, "Bob wins", "TEAM", List.of("race"), "Bob")))
                        .andReturn();
                return new PutOutcome(res.getResponse().getStatus(), res.getResponse().getHeader(HttpHeaders.ETAG));
            });

            PutOutcome o1 = f1.get(10, TimeUnit.SECONDS);
            PutOutcome o2 = f2.get(10, TimeUnit.SECONDS);
            List<PutOutcome> outcomes = List.of(o1, o2);

            assertThat(outcomes).extracting(PutOutcome::status).containsExactlyInAnyOrder(200, 412);
            PutOutcome winner = outcomes.stream().filter(o -> o.status() == 200).findFirst().orElseThrow();
            assertThat(winner.etag()).isEqualTo("\"1\"");
        } finally {
            pool.shutdownNow();
        }

        mvc.perform(get("/api/notes/" + noteId + "/revisions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2));

        MockMvc adviceMvc = MockMvcBuilders.standaloneSetup(new OptimisticLockStubController())
                .setControllerAdvice(apiErrorAdvice)
                .build();

        adviceMvc.perform(get("/test/optimistic-lock"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.title").value("Precondition Failed"));
    }

    @Test
    void validationErrorsReturnBadRequestWithFieldErrorsMap() throws Exception {
        String aliceToken = loginAs("alice");

        String invalidPayload = """
                {
                  "title": "   ",
                  "content": "",
                  "visibility": null,
                  "changeSummary": "%s"
                }
                """.formatted("c".repeat(256));

        mvc.perform(post("/api/notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Failed"))
                .andExpect(jsonPath("$.detail").value("One or more fields are invalid"))
                .andExpect(jsonPath("$.errors.title").exists())
                .andExpect(jsonPath("$.errors.content").exists())
                .andExpect(jsonPath("$.errors.visibility").exists())
                .andExpect(jsonPath("$.errors.changeSummary").exists());

        mvc.perform(post("/api/notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{malformed-json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void softDeletedAndUnreadableNotesHideRevisionsAndUndeleteFollowsContract() throws Exception {
        String aliceToken = loginAs("alice");
        String bobToken = loginAs("bob");
        String carolToken = loginAs("carol");

        // Bob cannot inspect or restore revisions of Alice's PRIVATE note (#3)
        mvc.perform(get("/api/notes/3/revisions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/notes/3/revisions/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/notes/3/revisions/1/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\""))
                .andExpect(status().isNotFound());

        JsonNode created = createNote(
                aliceToken,
                "Soft Delete Lifecycle " + UUID.randomUUID(),
                "Public note body",
                "PUBLIC",
                List.of("lifecycle"),
                null);
        long noteId = created.get("id").asLong();

        mvc.perform(delete("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isNoContent());

        // Even owner receives 404 on revision endpoints while soft-deleted
        mvc.perform(get("/api/notes/" + noteId + "/revisions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/notes/" + noteId + "/revisions/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/notes/" + noteId + "/revisions/1/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\""))
                .andExpect(status().isNotFound());

        // Non-owner cannot undelete a PUBLIC note -> 404
        mvc.perform(post("/api/notes/" + noteId + "/undelete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + carolToken))
                .andExpect(status().isNotFound());

        // Owner undeletes -> 200 with ETag; second undelete on active note is idempotent (200 + ETag)
        mvc.perform(post("/api/notes/" + noteId + "/undelete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.ETAG));

        mvc.perform(post("/api/notes/" + noteId + "/undelete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.ETAG));
    }

    private List<Long> extractNoteIds(MvcResult result) throws Exception {
        JsonNode content = json.readTree(result.getResponse().getContentAsString()).get("content");
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : content) {
            ids.add(item.get("id").asLong());
        }
        return ids;
    }

    @RestController
    private static class OptimisticLockStubController {
        @GetMapping("/test/optimistic-lock")
        public void triggerOptimisticLock() {
            throw new ObjectOptimisticLockingFailureException(Note.class, 1L);
        }
    }
}
