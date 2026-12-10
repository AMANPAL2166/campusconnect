package com.campusconnect.collaboration;

import com.campusconnect.collaboration.api.event.CollabDecidedEvent;
import com.campusconnect.collaboration.api.event.CollabRequestedEvent;
import com.campusconnect.support.IntegrationTest;
import com.campusconnect.support.TestUsers;
import com.campusconnect.support.TestUsers.TestUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@IntegrationTest
@RecordApplicationEvents
class CollaborationApiIT {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationEvents events;
    @Autowired EntityManagerFactory emf;

    TestUsers users;

    @BeforeEach
    void setUp() { users = new TestUsers(mvc, om); }

    // ---------- helpers ----------
    private long collabPost(TestUser author) throws Exception {
        String body = mvc.perform(post("/api/v1/posts").header("Authorization", author.bearer())
                        .contentType(APPLICATION_JSON)
                        .content(om.writeValueAsString(Map.of("type", "PROJECT", "content", "Need teammates", "collabOpen", true))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return om.readTree(body).get("id").asLong();
    }
    private long plainPost(TestUser author) throws Exception {
        String body = mvc.perform(post("/api/v1/posts").header("Authorization", author.bearer())
                        .contentType(APPLICATION_JSON).content(om.writeValueAsString(Map.of("type", "IDEA", "content", "no collab"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return om.readTree(body).get("id").asLong();
    }
    private ResultActions join(TestUser u, long postId, Map<String, Object> body) throws Exception {
        return mvc.perform(post("/api/v1/posts/" + postId + "/collab-requests").header("Authorization", u.bearer())
                .contentType(APPLICATION_JSON).content(om.writeValueAsString(body)));
    }
    private ResultActions join(TestUser u, long postId) throws Exception { return join(u, postId, Map.of()); }
    private long joinId(TestUser u, long postId) throws Exception {
        return om.readTree(join(u, postId, Map.of("message", "I can help"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
    private ResultActions act(TestUser u, long requestId, String verb) throws Exception {
        return mvc.perform(post("/api/v1/collab-requests/" + requestId + "/" + verb).header("Authorization", u.bearer()));
    }
    private ResultActions getAs(String url, TestUser u) throws Exception {
        return mvc.perform(get(url).header("Authorization", u.bearer()));
    }
    private JsonNode json(ResultActions r) throws Exception {
        return om.readTree(r.andReturn().getResponse().getContentAsString());
    }
    private String dbStatus(long requestId) {
        return jdbc.queryForObject("SELECT status FROM collaboration_requests WHERE id = ?", String.class, requestId);
    }
    private int rows(long postId, long userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM collaboration_requests WHERE post_id = ? AND requester_id = ?",
                Integer.class, postId, userId);
    }
    private String viewerStatus(TestUser viewer, long postId) throws Exception {
        JsonNode n = json(getAs("/api/v1/posts/" + postId, viewer).andExpect(status().isOk())).get("viewer").get("collabRequestStatus");
        return n.isNull() ? null : n.asText();
    }
    private long decidedEvents(long requestId) {
        return events.stream(CollabDecidedEvent.class).filter(e -> e.requestId() == requestId).count();
    }

    // ---------- create ----------
    @Test
    void create_returns201Pending_requesterComesFromToken_oneEvent() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        long post = collabPost(author);

        JsonNode res = json(join(me, post, Map.of("message", "  I know React  ")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.message").value("I know React"))      // trimmed
                .andExpect(jsonPath("$.decidedAt").doesNotExist()));
        long id = res.get("id").asLong();

        assertThat(jdbc.queryForObject("SELECT requester_id FROM collaboration_requests WHERE id = ?", Long.class, id)).isEqualTo(me.id());
        assertThat(events.stream(CollabRequestedEvent.class)
                .filter(e -> e.requestId() == id && e.postAuthorId() == author.id() && e.requesterId() == me.id()).count()).isEqualTo(1);
    }

    @Test
    void create_messageIsOptional_butCappedAt500() throws Exception {
        TestUser author = users.registerAndLogin();
        join(users.registerAndLogin(), collabPost(author), Map.of()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").doesNotExist());
        join(users.registerAndLogin(), collabPost(author), Map.of("message", "x".repeat(501)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void create_businessRuleErrors() throws Exception {
        TestUser author = users.registerAndLogin(), other = users.registerAndLogin();
        long open = collabPost(author);

        join(author, open).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CANNOT_REQUEST_OWN_POST"));
        join(other, plainPost(author)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_A_COLLAB_POST"));
        join(other, 999_999_999L).andExpect(status().isNotFound());

        mvc.perform(put("/api/v1/posts/" + open + "/collab-status").header("Authorization", author.bearer())
                .contentType(APPLICATION_JSON).content("{\"status\":\"CLOSED\"}")).andExpect(status().isOk());
        join(other, open).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COLLAB_CLOSED"));
        assertThat(rows(open, other.id())).isZero();
    }

    @Test
    void create_unauthenticated_is401() throws Exception {
        mvc.perform(post("/api/v1/posts/1/collab-requests")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/collab-requests/1/accept")).andExpect(status().isUnauthorized());
    }

    @Test
    void secondLiveRequest_is409_butAfterCancelYouMayReapply() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        long post = collabPost(author);
        long first = joinId(me, post);

        join(me, post).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_REQUESTED"));
        act(me, first, "cancel").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));

        long second = joinId(me, post);                                          // allowed: the cancelled row is not "live"
        assertThat(second).isNotEqualTo(first);
        assertThat(rows(post, me.id())).isEqualTo(2);                            // history is kept
        join(me, post).andExpect(status().isConflict());                         // and live again
    }

    @Test
    void afterRejection_theSameUserCannotApplyAgain() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        long post = collabPost(author);
        act(author, joinId(me, post), "reject").andExpect(status().isOk());
        join(me, post).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REQUEST_REJECTED_BEFORE"));
    }

    @Test
    void twentyParallelRequests_exactlyOneRow_oneCreated_nineteenConflicts() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        long post = collabPost(author);
        int n = 20;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            results.add(pool.submit(() -> { go.await(); return join(me, post).andReturn().getResponse().getStatus(); }));
        }
        go.countDown();

        int created = 0, conflicts = 0;
        for (Future<Integer> f : results) {
            int s = f.get(60, TimeUnit.SECONDS);
            if (s == 201) created++;
            if (s == 409) conflicts++;
        }
        pool.shutdown();

        assertThat(created).isEqualTo(1);
        assertThat(conflicts).isEqualTo(n - 1);
        assertThat(rows(post, me.id())).isEqualTo(1);                            // the unique index is the referee
    }

    // ---------- the generated-column trick, proven at DB level ----------
    @Test
    void database_allowsManyDeadRows_butOnlyOneLiveRowPerUserAndPost() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        long post = collabPost(author);
        String sql = "INSERT INTO collaboration_requests (post_id, requester_id, status) VALUES (?, ?, ?)";

        jdbc.update(sql, post, me.id(), "CANCELLED");
        jdbc.update(sql, post, me.id(), "CANCELLED");                            // NULL active_flag: no collision
        jdbc.update(sql, post, me.id(), "REJECTED");
        jdbc.update(sql, post, me.id(), "PENDING");                              // the one live row
        assertThatThrownBy(() -> jdbc.update(sql, post, me.id(), "PENDING")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(sql, post, me.id(), "ACCEPTED")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(sql, post, me.id(), "WHATEVER")).isInstanceOf(DataIntegrityViolationException.class); // CHECK
        assertThat(rows(post, me.id())).isEqualTo(4);
    }

    // ---------- accept / reject / cancel ----------
    @Test
    void accept_onlyPostAuthor_otherwise404_andDecisionIsFinal() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin(), stranger = users.registerAndLogin();
        long post = collabPost(author);
        long req = joinId(me, post);

        act(stranger, req, "accept").andExpect(status().isNotFound());           // private: existence not confirmed
        act(me, req, "accept").andExpect(status().isNotFound());                 // the requester cannot approve themselves
        act(author, 999_999_999L, "accept").andExpect(status().isNotFound());
        assertThat(dbStatus(req)).isEqualTo("PENDING");

        act(author, req, "accept").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED")).andExpect(jsonPath("$.decidedAt").exists());
        assertThat(dbStatus(req)).isEqualTo("ACCEPTED");
        assertThat(decidedEvents(req)).isEqualTo(1);

        act(author, req, "accept").andExpect(status().isConflict())              // double click
                .andExpect(jsonPath("$.code").value("REQUEST_NOT_PENDING"))
                .andExpect(jsonPath("$.currentStatus").value("ACCEPTED"));
        act(author, req, "reject").andExpect(status().isConflict()).andExpect(jsonPath("$.currentStatus").value("ACCEPTED"));
        act(me, req, "cancel").andExpect(status().isConflict());                 // ACCEPTED cannot be cancelled in the MVP
        assertThat(decidedEvents(req)).isEqualTo(1);                             // failed attempts sent nothing
    }

    @Test
    void reject_works_andCancelIsRequesterOnly_andSendsNoDecisionEvent() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        long post = collabPost(author);

        long r1 = joinId(me, post);
        act(author, r1, "cancel").andExpect(status().isNotFound());              // author is not the requester
        act(me, r1, "cancel").andExpect(status().isOk());
        assertThat(decidedEvents(r1)).isZero();                                  // cancel is quiet

        long r2 = joinId(me, post);
        act(author, r2, "reject").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        assertThat(events.stream(CollabDecidedEvent.class)
                .filter(e -> e.requestId() == r2 && e.decision() == CollabDecidedEvent.Decision.REJECTED).count()).isEqualTo(1);
    }

    @Test
    void closingThePost_blocksNewRequests_butPendingOnesCanStillBeDecided() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin(), late = users.registerAndLogin();
        long post = collabPost(author);
        long req = joinId(me, post);

        mvc.perform(put("/api/v1/posts/" + post + "/collab-status").header("Authorization", author.bearer())
                .contentType(APPLICATION_JSON).content("{\"status\":\"CLOSED\"}")).andExpect(status().isOk());
        join(late, post).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COLLAB_CLOSED"));
        act(author, req, "accept").andExpect(status().isOk());
    }

    @Test
    void deletedPost_hidesItsRequestsFromTheAuthorWorkflow() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        long post = collabPost(author);
        long req = joinId(me, post);
        mvc.perform(delete("/api/v1/posts/" + post).header("Authorization", author.bearer())).andExpect(status().isNoContent());

        act(author, req, "accept").andExpect(status().isNotFound());
        getAs("/api/v1/posts/" + post + "/collab-requests", author).andExpect(status().isNotFound());
        act(me, req, "cancel").andExpect(status().isOk());                       // the requester can always withdraw
        JsonNode mine = json(getAs("/api/v1/users/me/collab-requests", me)).get("items");
        assertThat(mine.get(0).get("post").isNull()).isTrue();                   // "post no longer available"
    }

    @Test
    void acceptRacingWithCancel_exactlyOneWins_andTheDatabaseAgrees() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        for (int round = 0; round < 8; round++) {
            long post = collabPost(author);
            long req = joinId(me, post);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch go = new CountDownLatch(1);
            Future<Integer> accept = pool.submit(() -> { go.await(); return act(author, req, "accept").andReturn().getResponse().getStatus(); });
            Future<Integer> cancel = pool.submit(() -> { go.await(); return act(me, req, "cancel").andReturn().getResponse().getStatus(); });
            go.countDown();
            int a = accept.get(30, TimeUnit.SECONDS), c = cancel.get(30, TimeUnit.SECONDS);
            pool.shutdown();

            assertThat(List.of(a, c)).containsExactlyInAnyOrder(200, 409);       // never both, never neither
            assertThat(dbStatus(req)).isEqualTo(a == 200 ? "ACCEPTED" : "CANCELLED");
        }
    }

    // ---------- lists ----------
    @Test
    void inbox_onlyForPostAuthor_filtersByStatus_showsRequesterSkills_andPages() throws Exception {
        TestUser author = users.registerAndLogin(), stranger = users.registerAndLogin();
        long post = collabPost(author);
        List<TestUser> applicants = new ArrayList<>();
        for (int i = 0; i < 3; i++) applicants.add(users.registerAndLogin());
        mvc.perform(put("/api/v1/users/me/skills").header("Authorization", applicants.get(0).bearer())
                .contentType(APPLICATION_JSON).content("{\"skills\":[\"React\",\"Java\"],\"interests\":[]}")).andExpect(status().isOk());
        List<Long> ids = new ArrayList<>();
        for (TestUser a : applicants) ids.add(joinId(a, post));
        act(author, ids.get(1), "reject").andExpect(status().isOk());

        getAs("/api/v1/posts/" + post + "/collab-requests", stranger).andExpect(status().isNotFound());
        getAs("/api/v1/posts/" + post + "/collab-requests", applicants.get(0)).andExpect(status().isNotFound());

        JsonNode pending = json(getAs("/api/v1/posts/" + post + "/collab-requests?status=PENDING", author).andExpect(status().isOk())).get("items");
        assertThat(pending.size()).isEqualTo(2);
        assertThat(pending.get(0).get("id").asLong()).isEqualTo(ids.get(2));     // newest first
        assertThat(pending.get(1).get("requester").get("skills")).extracting(JsonNode::asText).containsExactly("java", "react");
        assertThat(pending.get(0).get("requester").has("email")).isFalse();

        List<Long> seen = new ArrayList<>();
        String cursor = null;
        do {
            JsonNode body = json(getAs("/api/v1/posts/" + post + "/collab-requests?limit=2" + (cursor == null ? "" : "&cursor=" + cursor), author));
            body.get("items").forEach(x -> seen.add(x.get("id").asLong()));
            cursor = body.get("nextCursor").isNull() ? null : body.get("nextCursor").asText();
        } while (cursor != null);
        assertThat(seen).containsExactly(ids.get(2), ids.get(1), ids.get(0));    // all statuses, no repeats

        getAs("/api/v1/posts/" + post + "/collab-requests?status=BANANA", author).andExpect(status().isBadRequest());
    }

    @Test
    void myRequests_showPostPreview_andFilterByStatus() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        long p1 = collabPost(author), p2 = collabPost(author);
        long r1 = joinId(me, p1), r2 = joinId(me, p2);
        act(me, r1, "cancel").andExpect(status().isOk());

        JsonNode all = json(getAs("/api/v1/users/me/collab-requests", me).andExpect(status().isOk())).get("items");
        assertThat(all.get(0).get("id").asLong()).isEqualTo(r2);                 // newest first
        assertThat(all.get(0).get("post").get("contentPreview").asText()).isEqualTo("Need teammates");
        assertThat(all.get(0).get("post").get("authorId").asLong()).isEqualTo(author.id());

        JsonNode pending = json(getAs("/api/v1/users/me/collab-requests?status=PENDING", me)).get("items");
        assertThat(pending.size()).isEqualTo(1);
        assertThat(json(getAs("/api/v1/users/me/collab-requests", author)).get("items").size()).isZero();   // private to its owner
    }

    // ---------- post card integration ----------
    @Test
    void postCard_showsMyLatestRequestStatus_andNullForEveryoneElse() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin(), other = users.registerAndLogin();
        long post = collabPost(author);

        assertThat(viewerStatus(me, post)).isNull();
        long req = joinId(me, post);
        assertThat(viewerStatus(me, post)).isEqualTo("PENDING");
        assertThat(viewerStatus(other, post)).isNull();                          // nobody else sees it
        assertThat(viewerStatus(author, post)).isNull();

        act(me, req, "cancel").andExpect(status().isOk());
        assertThat(viewerStatus(me, post)).isEqualTo("CANCELLED");
        joinId(me, post);
        assertThat(viewerStatus(me, post)).isEqualTo("PENDING");                 // latest request wins
    }

    @Test
    void feedWithManyCollabPosts_addsOneQuery_notOnePerPost() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        List<Long> posts = new ArrayList<>();
        for (int i = 0; i < 10; i++) posts.add(collabPost(author));
        for (int i = 0; i < 5; i++) joinId(me, posts.get(i));

        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        JsonNode items = json(getAs("/api/v1/feed/campus?limit=20", me).andExpect(status().isOk())).get("items");

        Map<Long, String> byPost = new HashMap<>();
        items.forEach(n -> { JsonNode s = n.get("viewer").get("collabRequestStatus"); byPost.put(n.get("id").asLong(), s.isNull() ? null : s.asText()); });
        for (int i = 0; i < 10; i++) assertThat(byPost.get(posts.get(i))).isEqualTo(i < 5 ? "PENDING" : null);
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(9);     // fixed, regardless of page size
    }
}