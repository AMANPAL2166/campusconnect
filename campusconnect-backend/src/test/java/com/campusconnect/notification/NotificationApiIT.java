package com.campusconnect.notification;

import com.campusconnect.notification.service.NotificationPurger;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@IntegrationTest
class NotificationApiIT {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired JdbcTemplate jdbc;
    @Autowired NotificationPurger purger;
    @Autowired EntityManagerFactory emf;

    TestUsers users;

    @BeforeEach
    void setUp() { users = new TestUsers(mvc, om); }

    // ---------- helpers ----------
    private ResultActions getAs(String url, TestUser u) throws Exception {
        return mvc.perform(get(url).header("Authorization", u.bearer()));
    }
    private ResultActions postAs(String url, TestUser u) throws Exception {
        return mvc.perform(post(url).header("Authorization", u.bearer()));
    }
    private JsonNode json(ResultActions r) throws Exception { return om.readTree(r.andReturn().getResponse().getContentAsString()); }

    private void follow(TestUser me, long target) throws Exception {
        mvc.perform(put("/api/v1/users/" + target + "/follow").header("Authorization", me.bearer())).andExpect(status().isNoContent());
    }
    private void unfollow(TestUser me, long target) throws Exception {
        mvc.perform(delete("/api/v1/users/" + target + "/follow").header("Authorization", me.bearer())).andExpect(status().isNoContent());
    }
    private void like(TestUser me, long post) throws Exception {
        mvc.perform(put("/api/v1/posts/" + post + "/like").header("Authorization", me.bearer())).andExpect(status().isNoContent());
    }
    private void unlike(TestUser me, long post) throws Exception {
        mvc.perform(delete("/api/v1/posts/" + post + "/like").header("Authorization", me.bearer())).andExpect(status().isNoContent());
    }
    private long createPost(TestUser u, boolean collab) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("type", "PROJECT", "content", "notify me"));
        if (collab) body.put("collabOpen", true);
        String res = mvc.perform(post("/api/v1/posts").header("Authorization", u.bearer()).contentType(APPLICATION_JSON)
                .content(om.writeValueAsString(body))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return om.readTree(res).get("id").asLong();
    }
    private void comment(TestUser u, long post) throws Exception {
        mvc.perform(post("/api/v1/posts/" + post + "/comments").header("Authorization", u.bearer()).contentType(APPLICATION_JSON)
                .content("{\"content\":\"nice\"}")).andExpect(status().isCreated());
    }
    private long join(TestUser u, long post) throws Exception {
        String res = mvc.perform(post("/api/v1/posts/" + post + "/collab-requests").header("Authorization", u.bearer())
                .contentType(APPLICATION_JSON).content("{}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return om.readTree(res).get("id").asLong();
    }
    private JsonNode items(TestUser u) throws Exception { return json(getAs("/api/v1/notifications", u).andExpect(status().isOk())).get("items"); }
    private long unread(TestUser u) throws Exception { return json(getAs("/api/v1/notifications/unread-count", u).andExpect(status().isOk())).get("unread").asLong(); }
    private List<String> types(TestUser u) throws Exception {
        List<String> out = new ArrayList<>();
        items(u).forEach(n -> out.add(n.get("type").asText()));
        return out;
    }

    // ---------- follow ----------
    @Test
    void follow_notifiesTheFollowee_withActorAndTarget_retriesAddNothing() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin();
        follow(b, a.id());
        follow(b, a.id());                                   // retry: no second notification
        follow(b, a.id());

        JsonNode list = items(a);
        assertThat(list.size()).isEqualTo(1);
        JsonNode n = list.get(0);
        assertThat(n.get("type").asText()).isEqualTo("NEW_FOLLOWER");
        assertThat(n.get("actor").get("id").asLong()).isEqualTo(b.id());
        assertThat(n.get("actor").get("displayName").asText()).isEqualTo("Test User");
        assertThat(n.get("target").get("type").asText()).isEqualTo("USER");
        assertThat(n.get("target").get("id").asLong()).isEqualTo(b.id());
        assertThat(n.get("read").asBoolean()).isFalse();
        assertThat(unread(a)).isEqualTo(1);
        assertThat(unread(b)).isZero();                      // the actor gets nothing
    }

    @Test
    void followUnfollowFollow_doesNotStackUnreadDuplicates_butAReadOneAllowsANewOne() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin();
        follow(b, a.id()); unfollow(b, a.id()); follow(b, a.id());
        assertThat(unread(a)).isEqualTo(1);                  // suppressed: an identical unread one waits

        long id = items(a).get(0).get("id").asLong();
        postAs("/api/v1/notifications/" + id + "/read", a).andExpect(status().isNoContent());
        unfollow(b, a.id()); follow(b, a.id());
        assertThat(unread(a)).isEqualTo(1);                  // the old one was read, so a genuinely new one is fine
        assertThat(items(a).size()).isEqualTo(2);
    }

    // ---------- like ----------
    @Test
    void like_notifiesTheAuthor_notYourself_andLikeUnlikeLikeStaysOne() throws Exception {
        TestUser author = users.registerAndLogin(), fan = users.registerAndLogin();
        long post = createPost(author, false);

        like(author, post);                                  // own post: no notification
        assertThat(unread(author)).isZero();

        like(fan, post); unlike(fan, post); like(fan, post);
        assertThat(types(author)).containsExactly("POST_LIKED");
        JsonNode n = items(author).get(0);
        assertThat(n.get("target").get("type").asText()).isEqualTo("POST");
        assertThat(n.get("target").get("id").asLong()).isEqualTo(post);
        assertThat(n.get("actor").get("id").asLong()).isEqualTo(fan.id());
    }

    // ---------- comment ----------
    @Test
    void comment_notifiesThePostAuthor_notYourself_andEveryCommentCounts() throws Exception {
        TestUser author = users.registerAndLogin(), other = users.registerAndLogin();
        long post = createPost(author, false);

        comment(author, post);                               // own comment: nothing
        assertThat(unread(author)).isZero();
        comment(other, post);
        comment(other, post);                                // no suppression for comments
        assertThat(types(author)).containsExactly("COMMENT_ADDED", "COMMENT_ADDED");
    }

    // ---------- collaboration ----------
    @Test
    void collabLifecycle_notifiesTheRightSide_andCancelIsQuiet() throws Exception {
        TestUser author = users.registerAndLogin(), me = users.registerAndLogin();
        long post = createPost(author, true);

        long r1 = join(me, post);
        assertThat(types(author)).containsExactly("COLLAB_REQUESTED");
        assertThat(unread(me)).isZero();

        postAs("/api/v1/collab-requests/" + r1 + "/cancel", me).andExpect(status().isOk());
        assertThat(types(author)).containsExactly("COLLAB_REQUESTED");     // cancel sent nothing
        assertThat(unread(me)).isZero();

        long r2 = join(me, post);
        postAs("/api/v1/collab-requests/" + r2 + "/accept", author).andExpect(status().isOk());
        assertThat(types(me)).containsExactly("COLLAB_ACCEPTED");
        assertThat(items(me).get(0).get("actor").get("id").asLong()).isEqualTo(author.id());

        TestUser second = users.registerAndLogin();
        long r3 = join(second, post);
        postAs("/api/v1/collab-requests/" + r3 + "/reject", author).andExpect(status().isOk());
        assertThat(types(second)).containsExactly("COLLAB_REJECTED");
    }

    // ---------- list ----------
    @Test
    void list_newestFirst_pagesWithoutRepeats_usesTwoQueries_andRejectsBadCursor() throws Exception {
        TestUser a = users.registerAndLogin();
        List<Long> followers = new ArrayList<>();
        for (int i = 0; i < 5; i++) { TestUser f = users.registerAndLogin(); follow(f, a.id()); followers.add(f.id()); }

        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        JsonNode p1 = json(getAs("/api/v1/notifications?limit=2", a).andExpect(status().isOk()));
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(3);    // notifications + actors, not one per item

        List<Long> seenActors = new ArrayList<>();
        String cursor = null;
        JsonNode body = p1;
        int pages = 0;
        while (true) {
            body.get("items").forEach(n -> seenActors.add(n.get("actor").get("id").asLong()));
            pages++;
            if (body.get("nextCursor").isNull()) break;
            cursor = body.get("nextCursor").asText();
            body = json(getAs("/api/v1/notifications?limit=2&cursor=" + cursor, a));
        }
        List<Long> expected = new ArrayList<>(followers);
        Collections.reverse(expected);
        assertThat(seenActors).containsExactlyElementsOf(expected);             // newest first, none repeated or skipped
        assertThat(pages).isEqualTo(3);

        getAs("/api/v1/notifications?cursor=garbage", a).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
        getAs("/api/v1/notifications?limit=0", a).andExpect(status().isBadRequest());
    }

    // ---------- read / read-all ----------
    @Test
    void markRead_isIdempotent_ownerOnly_andUnreadCountDrops() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin(), stranger = users.registerAndLogin();
        follow(b, a.id());
        long id = items(a).get(0).get("id").asLong();

        postAs("/api/v1/notifications/" + id + "/read", stranger).andExpect(status().isNotFound());    // private: 404
        postAs("/api/v1/notifications/999999999/read", a).andExpect(status().isNotFound());
        assertThat(unread(a)).isEqualTo(1);

        postAs("/api/v1/notifications/" + id + "/read", a).andExpect(status().isNoContent());
        postAs("/api/v1/notifications/" + id + "/read", a).andExpect(status().isNoContent());           // idempotent
        assertThat(unread(a)).isZero();
        assertThat(items(a).get(0).get("read").asBoolean()).isTrue();
    }

    @Test
    void readAll_onlyAffectsTheCaller() throws Exception {
        TestUser a = users.registerAndLogin(), c = users.registerAndLogin(), f1 = users.registerAndLogin(), f2 = users.registerAndLogin();
        follow(f1, a.id()); follow(f2, a.id()); follow(f1, c.id());
        assertThat(unread(a)).isEqualTo(2);

        postAs("/api/v1/notifications/read-all", a).andExpect(status().isNoContent());
        assertThat(unread(a)).isZero();
        assertThat(unread(c)).isEqualTo(1);                  // someone else's notifications untouched
        postAs("/api/v1/notifications/read-all", a).andExpect(status().isNoContent());   // idempotent
    }

    // ---------- the poll ----------
    @Test
    void unreadCount_isCappedAt100_andNeverCached() throws Exception {
        TestUser a = users.registerAndLogin();
        jdbc.update("INSERT INTO notifications (recipient_id, type) "
                + "WITH RECURSIVE n AS (SELECT 1 AS i UNION ALL SELECT i + 1 FROM n WHERE i < 120) "
                + "SELECT ?, 'POST_LIKED' FROM n", a.id());
        getAs("/api/v1/notifications/unread-count", a).andExpect(status().isOk())
                .andExpect(jsonPath("$.unread").value(100))                       // 120 unread, work bounded at 100
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void unauthenticated_is401() throws Exception {
        mvc.perform(get("/api/v1/notifications/unread-count")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/notifications/read-all")).andExpect(status().isUnauthorized());
    }

    // ---------- retention ----------
    @Test
    void purge_removesOnlyRowsOlderThanTheCutoff() throws Exception {
        TestUser a = users.registerAndLogin();
        jdbc.update("INSERT INTO notifications (recipient_id, type, created_at) VALUES (?, 'POST_LIKED', DATE_SUB(NOW(6), INTERVAL 100 DAY))", a.id());
        jdbc.update("INSERT INTO notifications (recipient_id, type, created_at) VALUES (?, 'POST_LIKED', DATE_SUB(NOW(6), INTERVAL 5 DAY))", a.id());

        int removed = purger.purgeOlderThan(Instant.now().minus(90, ChronoUnit.DAYS));

        assertThat(removed).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_id = ? AND created_at < DATE_SUB(NOW(6), INTERVAL 90 DAY)",
                Integer.class, a.id())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_id = ?", Integer.class, a.id())).isEqualTo(1);
    }
}