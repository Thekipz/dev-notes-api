package com.devnotes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class NotesApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private String loginAs(String username, String password) throws Exception {
        String body = json.writeValueAsString(java.util.Map.of("username", username, "password", password));
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.username").value(username))
                .andReturn();

        JsonNode node = json.readTree(result.getResponse().getContentAsString());
        return node.get("accessToken").asText();
    }

    @Test
    void authenticationGuardsProtectedRoutesAndRejectsBadPasswords() throws Exception {
        mvc.perform(get("/api/notes"))
                .andExpect(status().isUnauthorized());

        String badLogin = json.writeValueAsString(java.util.Map.of("username", "alice", "password", "wrong"));
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badLogin))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Authentication Failed"));

        String aliceToken = loginAs("alice", "password123");
        mvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.teamName").value("platform"));
    }

    @Test
    void enforcesCrossTeamVisibilityAndOwnerOnlyControls() throws Exception {
        String bobToken = loginAs("bob", "password123");
        String carolToken = loginAs("carol", "password123");

        // Bob (platform) cannot see Alice's PRIVATE note (#3) or Carol's payments TEAM note (#4) -> 404
        mvc.perform(get("/api/notes/3").header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/notes/4").header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isNotFound());

        // Carol (payments) can read Alice's PUBLIC note (#1), but editing returns 403 Forbidden
        MvcResult publicGet = mvc.perform(get("/api/notes/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + carolToken))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andReturn();
        String publicEtag = publicGet.getResponse().getHeader(HttpHeaders.ETAG);

        String editPayload = """
                {
                  "title": "Unauthorized Edit",
                  "content": "Should fail",
                  "visibility": "PUBLIC",
                  "tags": ["postgres"]
                }
                """;
        mvc.perform(put("/api/notes/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + carolToken)
                        .header(HttpHeaders.IF_MATCH, publicEtag)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(editPayload))
                .andExpect(status().isForbidden());

        // Bob (same team as Alice) can edit TEAM note (#2), but cannot change visibility or delete it
        MvcResult teamGet = mvc.perform(get("/api/notes/2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andReturn();
        String teamEtag = teamGet.getResponse().getHeader(HttpHeaders.ETAG);

        String visibilityEscalation = """
                {
                  "title": "Locking out owner",
                  "content": "Attempt private flip",
                  "visibility": "PRIVATE",
                  "tags": ["platform"]
                }
                """;
        mvc.perform(put("/api/notes/2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                        .header(HttpHeaders.IF_MATCH, teamEtag)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(visibilityEscalation))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/notes/2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void enforcesOptimisticLockingAndTracksRevisionsWithRestore() throws Exception {
        String aliceToken = loginAs("alice", "password123");
        String bobToken = loginAs("bob", "password123");

        String createBody = """
                {
                  "title": "Kafka Consumer Tuning",
                  "content": "Initial max.poll.records = 200",
                  "visibility": "TEAM",
                  "tags": ["Kafka", "Performance"],
                  "changeSummary": "Draft notes"
                }
                """;
        MvcResult createResult = mvc.perform(post("/api/notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
                .andExpect(jsonPath("$.tags[0]").value("kafka"))
                .andReturn();

        long noteId = json.readTree(createResult.getResponse().getContentAsString()).get("id").asLong();

        // Missing If-Match -> 428 Precondition Required
        String bobUpdate = """
                {
                  "title": "Kafka Consumer Tuning v2",
                  "content": "Raised max.poll.records = 500",
                  "visibility": "TEAM",
                  "tags": ["kafka", "tuning"],
                  "changeSummary": "Bumped poll size"
                }
                """;
        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bobUpdate))
                .andExpect(status().isPreconditionRequired());

        // Matching If-Match -> 200 OK and bumped ETag
        MvcResult updateResult = mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bobUpdate))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"1\""))
                .andReturn();
        String latestEtag = updateResult.getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(latestEtag).isEqualTo("\"1\"");

        // Stale If-Match ("0") -> 412 Precondition Failed
        mvc.perform(put("/api/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bobUpdate))
                .andExpect(status().isPreconditionFailed());

        // Revision history contains 2 revisions (latest first)
        mvc.perform(get("/api/notes/" + noteId + "/revisions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].revisionNumber").value(2))
                .andExpect(jsonPath("$.content[0].editedByUsername").value("bob"))
                .andExpect(jsonPath("$.content[1].revisionNumber").value(1));

        // Restore revision 1 using latest ETag -> creates revision 3 with original title/tags
        mvc.perform(post("/api/notes/" + noteId + "/revisions/1/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .header(HttpHeaders.IF_MATCH, latestEtag))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"2\""))
                .andExpect(jsonPath("$.title").value("Kafka Consumer Tuning"))
                .andExpect(jsonPath("$.content").value("Initial max.poll.records = 200"));

        mvc.perform(get("/api/notes/" + noteId + "/revisions/3")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changeSummary").value("Restored from revision 1"));
    }

    @Test
    void softDeleteHidesNoteFromReadsAndSearchUntilOwnerUndeletes() throws Exception {
        String aliceToken = loginAs("alice", "password123");
        String bobToken = loginAs("bob", "password123");

        mvc.perform(delete("/api/notes/2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/notes/2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/notes")
                        .param("tag", "oncall")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));

        // Non-owner cannot undelete -> 404
        mvc.perform(post("/api/notes/2/undelete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isNotFound());

        // Owner undeletes -> note is readable and searchable again
        mvc.perform(post("/api/notes/2/undelete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Platform On-Call Escalation Notes"));

        mvc.perform(get("/api/notes")
                        .param("tag", "oncall")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void searchSupportsKeywordTagVisibilityAndOpenApiDocsAreExposed() throws Exception {
        String aliceToken = loginAs("alice", "password123");

        mvc.perform(get("/api/notes")
                        .param("q", "pgbouncer")
                        .param("tag", "postgres")
                        .param("visibility", "PUBLIC")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(1));

        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Developer Notes REST API"));
    }
}
