package com.campusconnect.social;

import com.campusconnect.social.api.event.CommentAddedEvent;
import com.campusconnect.social.api.event.PostLikedEvent;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@IntegrationTest
@RecordApplicationEvents
class LikeCommentApiIT {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationEvents events;
    @Autowired EntityManagerFactory emf;

    TestUsers users;

    @BeforeEach
    void setUp() { users = new TestUsers(mvc, om); }

    // ---------- helpers ----------
    private long createPost(TestUser u, String content) throws Exception {
        String body = mvc.perform(post("/api/v1/posts").header("Authorization", u.bearer())
                        .contentType(APPLICATION_JSON).content(om.writeValueAsString(Map.of("type", "IDEA", "content", content))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return om.readTree(body).get("id").asLong();
    }
    private ResultActions like(TestUser u, long postId) throws Exception {
        return mvc.perform(put("/api/v1/posts/" + postId + "/like").header("Authorization", u.bearer()));
    }
    private ResultActions unlike(TestUser u, long postId) throws Exception {
        return mvc.perform(delete("/api/v1/posts/" + postId + "/like").header("Authorization", u.bearer()));
    }
    private ResultActions comment(TestUser u, long postId, String content) throws Exception {
        return mvc.perform(post("/api/v1/posts/" + postId + "/comments").header("Authorization", u.bearer())
                .contentType(APPLICATION_JSON).content(om.writeValueAsString(Map.of("content", content))));
    }
    private long commentId(TestUser u, long postId, String content) throws Exception {
        return json(comment(u, postId, content).andExpect(status().isCreated())).get("id").asLong();
    }
    private ResultActions deleteComment(TestUser u, long id) throws Exception {
        return mvc.perform(delete("/api/v1/comments/" + id).header("Authorization", u.bearer()));
    }
    private ResultActions getAs(String url, TestUser u) throws Exception {
        return mvc.perform(get(url).header("Authorization", u.bearer()));
    }
    private JsonNode json(ResultActions r) throws Exception {
        return om.readTree(r.andReturn().getResponse().getContentAsString());
    }
    private JsonNode getPost(TestUser u, long id) throws Exception {
        return json(getAs("/api/v1/posts/" + id, u).andExpect(status().isOk()));
    }
    private int likeRows(long postId, long userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM post_likes WHERE post_id = ? AND user_id = ?",
                Integer.class, postId, userId);
    }
    private long likeEvents(long postId) {
        return events.stream(PostLikedEvent.class).filter(e -> e.postId() == postId).count();
    }
    private long commentEvents(long postId) {
        return events.stream(CommentAddedEvent.class).filter(e -> e.postId() == postId).count();
    }
    private List<String> contents(JsonNode items) {
        List<String> out = new ArrayList<>();
        items.forEach(n -> out.add(n.get("content").asText()));
        return out;
    }

    // ---------- likes ----------
    @Test
    void like_isIdempotent_oneRow_oneEvent() throws Exception {
        TestUser author = users.registerAndLogin(), fan = users.registerAndLogin();
        long post = createPost(author, "like me");

        like(fan, post).andExpect(status().isNoContent());
        like(fan, post).andExpect(status().isNoContent());     // retry / double click
        like(fan, post).andExpect(status().isNoContent());

        assertThat(likeRows(post, fan.id())).isEqualTo(1);
        assertThat(likeEvents(post)).isEqualTo(1);              // one notification, not three
        assertThat(getPost(fan, post).get("stats").get("likeCount").asLong()).isEqualTo(1);
    }

    @Test
    void likingYourOwnPost_works_butSendsNoEvent() throws Exception {
        TestUser author = users.registerAndLogin();
        long post = createPost(author, "self love");
        like(author, post).andExpect(status().isNoContent());
        assertThat(likeRows(post, author.id())).isEqualTo(1);
        assertThat(likeEvents(post)).isZero();
    }

    @Test
    void unlike_isIdempotent_andReLikeIsAGenuineNewInsert() throws Exception {
        TestUser author = users.registerAndLogin(), fan = users.registerAndLogin();
        long post = createPost(author, "toggle");
        like(fan, post);

        unlike(fan, post).andExpect(status().isNoContent());
        unlike(fan, post).andExpect(status().isNoContent());    // already unliked: still 204
        assertThat(likeRows(post, fan.id())).isZero();

        like(fan, post).andExpect(status().isNoContent());
        assertThat(likeRows(post, fan.id())).isEqualTo(1);
        assertThat(likeEvents(post)).isEqualTo(2);              // like, unlike, like = two real inserts
    }

    @Test
    void likeOrUnlike_unknownOrDeletedPost_is404_andNotMistakenForDuplicate() throws Exception {
        TestUser a = users.registerAndLogin();
        like(a, 999_999_999L).andExpect(status().isNotFound());
        unlike(a, 999_999_999L).andExpect(status().isNotFound());

        long post = createPost(a, "soon gone");
        mvc.perform(delete("/api/v1/posts/" + post).header("Authorization", a.bearer())).andExpect(status().isNoContent());
        like(a, post).andExpect(status().isNotFound());
        assertThat(likeEvents(post)).isZero();
    }

    @Test
    void unauthenticated_is401() throws Exception {
        mvc.perform(put("/api/v1/posts/1/like")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/posts/1/comments")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/comments/1")).andExpect(status().isUnauthorized());
    }

    @Test
    void twentyParallelLikes_exactlyOneRow_andEveryCallSucceeds() throws Exception {
        TestUser author = users.registerAndLogin(), fan = users.registerAndLogin();
        long post = createPost(author, "viral");
        int n = 20;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch go = new CountDownLatch(1);

        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            results.add(pool.submit(() -> {
                go.await();
                return like(fan, post).andReturn().getResponse().getStatus();
            }));
        }
        go.countDown();
        for (Future<Integer> f : results) assertThat(f.get(60, TimeUnit.SECONDS)).isEqualTo(204);
        pool.shutdown();

        assertThat(likeRows(post, fan.id())).isEqualTo(1);       // the PRIMARY KEY is the referee
    }

    @Test
    void counts_andViewerFlag_areCorrectPerViewer() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin(), c = users.registerAndLogin();
        long post = createPost(a, "counted");
        like(b, post); like(c, post);

        JsonNode asB = getPost(b, post), asA = getPost(a, post);
        assertThat(asB.get("stats").get("likeCount").asLong()).isEqualTo(2);
        assertThat(asB.get("viewer").get("liked").asBoolean()).isTrue();
        assertThat(asA.get("viewer").get("liked").asBoolean()).isFalse();      // same post, different viewer

        unlike(b, post);
        assertThat(getPost(a, post).get("stats").get("likeCount").asLong()).isEqualTo(1);
    }

    // ---------- comments ----------
    @Test
    void createComment_returns201_authorFromToken_trimmed_countedInPost() throws Exception {
        TestUser author = users.registerAndLogin(), other = users.registerAndLogin();
        long post = createPost(author, "discuss");

        comment(other, post, "  I know React, DM me!  ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.author.id").value(other.id()))
                .andExpect(jsonPath("$.content").value("I know React, DM me!"))
                .andExpect(jsonPath("$.viewer.canDelete").value(true));
        assertThat(getPost(author, post).get("stats").get("commentCount").asLong()).isEqualTo(1);
    }

    @Test
    void createComment_validation_andUnknownPost() throws Exception {
        TestUser a = users.registerAndLogin();
        long post = createPost(a, "validate");
        comment(a, post, "   ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        comment(a, post, "x".repeat(1001)).andExpect(status().isBadRequest());
        comment(a, 999_999_999L, "hello").andExpect(status().isNotFound());
    }

    @Test
    void comments_listOldestFirst_pagedWithoutRepeats_andDeletedOnesVanish() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin();
        long post = createPost(a, "thread");
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) ids.add(commentId(b, post, "c" + i));

        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            JsonNode body = json(getAs("/api/v1/posts/" + post + "/comments?limit=2"
                    + (cursor == null ? "" : "&cursor=" + cursor), a).andExpect(status().isOk()));
            seen.addAll(contents(body.get("items")));
            cursor = body.get("nextCursor").isNull() ? null : body.get("nextCursor").asText();
            pages++;
        } while (cursor != null);
        assertThat(seen).containsExactly("c0", "c1", "c2", "c3", "c4");     // oldest first, nothing repeated or skipped
        assertThat(pages).isEqualTo(3);

        deleteComment(b, ids.get(2)).andExpect(status().isNoContent());
        assertThat(contents(json(getAs("/api/v1/posts/" + post + "/comments", a)).get("items")))
                .containsExactly("c0", "c1", "c3", "c4");
        assertThat(getPost(a, post).get("stats").get("commentCount").asLong()).isEqualTo(4);   // deleted not counted

        getAs("/api/v1/posts/" + post + "/comments?cursor=garbage", a).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
        getAs("/api/v1/posts/999999999/comments", a).andExpect(status().isNotFound());
    }

    @Test
    void deleteComment_commentAuthor_postAuthor_admin_allowed_strangerForbidden_secondDelete404() throws Exception {
        TestUser postAuthor = users.registerAndLogin(), commenter = users.registerAndLogin(), stranger = users.registerAndLogin();
        TestUser adminUser = users.registerAndLogin();
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", adminUser.id());
        TestUser admin = users.login(adminUser.email());
        long post = createPost(postAuthor, "moderation");

        long c1 = commentId(commenter, post, "by commenter");
        long c2 = commentId(commenter, post, "for post author to remove");
        long c3 = commentId(commenter, post, "for admin to remove");

        deleteComment(stranger, c1).andExpect(status().isForbidden());                 // IDOR guard
        deleteComment(commenter, c1).andExpect(status().isNoContent());                // own comment
        deleteComment(postAuthor, c2).andExpect(status().isNoContent());               // moderation on own post
        deleteComment(admin, c3).andExpect(status().isNoContent());
        deleteComment(commenter, c1).andExpect(status().isNotFound());                 // already gone
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM comments WHERE post_id = ? AND deleted_at IS NOT NULL",
                Integer.class, post)).isEqualTo(3);                                    // soft delete: rows remain
    }

    @Test
    void canDeleteFlag_matchesThePermissionRules() throws Exception {
        TestUser postAuthor = users.registerAndLogin(), commenter = users.registerAndLogin(), stranger = users.registerAndLogin();
        long post = createPost(postAuthor, "flags");
        commentId(commenter, post, "hello");

        for (Map.Entry<TestUser, Boolean> e : Map.of(commenter, true, postAuthor, true, stranger, false).entrySet()) {
            JsonNode first = json(getAs("/api/v1/posts/" + post + "/comments", e.getKey())).get("items").get(0);
            assertThat(first.get("viewer").get("canDelete").asBoolean()).isEqualTo(e.getValue());
        }
    }

    @Test
    void commentEvent_onlyWhenSomeoneElseComments() throws Exception {
        TestUser author = users.registerAndLogin(), other = users.registerAndLogin();
        long post = createPost(author, "events");
        comment(author, post, "talking to myself").andExpect(status().isCreated());
        assertThat(commentEvents(post)).isZero();
        comment(other, post, "hi").andExpect(status().isCreated());
        assertThat(commentEvents(post)).isEqualTo(1);
    }

    // ---------- N+1 guard with likes and comments ----------
    @Test
    void feedPageWithLikesAndComments_stillRunsAFixedNumberOfStatements() throws Exception {
        List<TestUser> people = new ArrayList<>();
        for (int i = 0; i < 5; i++) people.add(users.registerAndLogin());
        List<Long> postIds = new ArrayList<>();
        for (int i = 0; i < 20; i++) postIds.add(createPost(people.get(i % 5), "n+1 likes " + i));
        for (int i = 0; i < 20; i++) {
            like(people.get((i + 1) % 5), postIds.get(i));
            comment(people.get((i + 2) % 5), postIds.get(i), "nice " + i).andExpect(status().isCreated());
        }

        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        JsonNode items = json(getAs("/api/v1/feed/campus?limit=20", people.get(0)).andExpect(status().isOk())).get("items");

        assertThat(items.size()).isEqualTo(20);
        items.forEach(n -> {
            assertThat(n.get("stats").get("likeCount").asLong()).isEqualTo(1);
            assertThat(n.get("stats").get("commentCount").asLong()).isEqualTo(1);
        });
        // posts + authors + post_skills + like counts + comment counts + liked-by-me = 6 (skill names skipped: no skills).
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(8);
    }
}