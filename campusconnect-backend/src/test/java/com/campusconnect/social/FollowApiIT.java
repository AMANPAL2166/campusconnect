package com.campusconnect.social;

import com.campusconnect.social.api.event.UserFollowedEvent;
import com.campusconnect.support.IntegrationTest;
import com.campusconnect.support.TestUsers;
import com.campusconnect.support.TestUsers.TestUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class FollowApiIT {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationEvents events;

    TestUsers users;

    @BeforeEach
    void setUp() { users = new TestUsers(mvc, om); }

    // ---------- helpers ----------
    private ResultActions follow(TestUser me, long target) throws Exception {
        return mvc.perform(put("/api/v1/users/" + target + "/follow").header("Authorization", me.bearer()));
    }
    private ResultActions unfollow(TestUser me, long target) throws Exception {
        return mvc.perform(delete("/api/v1/users/" + target + "/follow").header("Authorization", me.bearer()));
    }
    private ResultActions getAs(String url, TestUser u) throws Exception {
        return mvc.perform(get(url).header("Authorization", u.bearer()));
    }
    private JsonNode json(ResultActions r) throws Exception {
        return om.readTree(r.andReturn().getResponse().getContentAsString());
    }
    private long post(TestUser u, String content) throws Exception {
        String body = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/posts")
                        .header("Authorization", u.bearer()).contentType(APPLICATION_JSON)
                        .content(om.writeValueAsString(Map.of("type", "IDEA", "content", content))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return om.readTree(body).get("id").asLong();
    }
    private int rows(long follower, long followee) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM follows WHERE follower_id = ? AND followee_id = ?",
                Integer.class, follower, followee);
    }
    private long eventsFor(long follower, long followee) {
        return events.stream(UserFollowedEvent.class)
                .filter(e -> e.followerId() == follower && e.followeeId() == followee).count();
    }
    private List<Long> ids(JsonNode items, String field) {
        List<Long> out = new ArrayList<>();
        items.forEach(n -> out.add(n.get(field).asLong()));
        return out;
    }

    // ---------- follow / unfollow ----------
    @Test
    void follow_isIdempotent_oneRow_oneEvent() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin();

        follow(a, b.id()).andExpect(status().isNoContent());
        follow(a, b.id()).andExpect(status().isNoContent());      // retry / double click: still 204
        follow(a, b.id()).andExpect(status().isNoContent());

        assertThat(rows(a.id(), b.id())).isEqualTo(1);
        assertThat(eventsFor(a.id(), b.id())).isEqualTo(1);        // no repeat "Asha followed you"
    }

    @Test
    void unfollow_isIdempotent_andFollowAgainWorks() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin();
        follow(a, b.id()).andExpect(status().isNoContent());

        unfollow(a, b.id()).andExpect(status().isNoContent());
        unfollow(a, b.id()).andExpect(status().isNoContent());     // not following any more: still 204
        assertThat(rows(a.id(), b.id())).isZero();

        follow(a, b.id()).andExpect(status().isNoContent());       // re-follow is a genuine new insert
        assertThat(rows(a.id(), b.id())).isEqualTo(1);
        assertThat(eventsFor(a.id(), b.id())).isEqualTo(2);
    }

    @Test
    void selfFollow_is400_andTheDatabaseCheckIsTheBackstop() throws Exception {
        TestUser a = users.registerAndLogin();
        follow(a, a.id()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CANNOT_FOLLOW_SELF"));
        assertThatThrownBy(() -> jdbc.update("INSERT INTO follows (follower_id, followee_id) VALUES (?, ?)", a.id(), a.id()))
                .isInstanceOf(DataIntegrityViolationException.class);   // even a buggy service could not create it
    }

    @Test
    void unknownTarget_is404_forBothVerbs_andNoEvent() throws Exception {
        TestUser a = users.registerAndLogin();
        follow(a, 999_999_999L).andExpect(status().isNotFound());   // NOT mistaken for "already following"
        unfollow(a, 999_999_999L).andExpect(status().isNotFound());
        assertThat(events.stream(UserFollowedEvent.class).filter(e -> e.followerId() == a.id()).count()).isZero();
    }

    @Test
    void unauthenticated_is401() throws Exception {
        mvc.perform(put("/api/v1/users/1/follow")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/feed/following")).andExpect(status().isUnauthorized());
    }

    @Test
    void twentyParallelFollows_exactlyOneRow_andEveryCallSucceeds() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin();
        int n = 20;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch go = new CountDownLatch(1);

        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            results.add(pool.submit(() -> {
                go.await();
                return follow(a, b.id()).andReturn().getResponse().getStatus();
            }));
        }
        go.countDown();
        for (Future<Integer> f : results) assertThat(f.get(60, TimeUnit.SECONDS)).isEqualTo(204);
        pool.shutdown();

        assertThat(rows(a.id(), b.id())).isEqualTo(1);             // the PRIMARY KEY is the referee, not Java
    }

    // ---------- lists + stats ----------
    @Test
    void followersAndFollowing_listsPageWithViewerFlag() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin(),
                c = users.registerAndLogin(), d = users.registerAndLogin();
        follow(b, a.id()); follow(c, a.id()); follow(d, a.id());   // b, c, d follow a
        follow(a, b.id());                                         // a follows b

        JsonNode p1 = json(getAs("/api/v1/users/" + a.id() + "/followers?limit=2", a).andExpect(status().isOk()));
        assertThat(ids(p1.get("items"), "id")).containsExactly(d.id(), c.id());   // newest account first
        assertThat(p1.get("nextCursor").isNull()).isFalse();
        JsonNode p2 = json(getAs("/api/v1/users/" + a.id() + "/followers?limit=2&cursor="
                + p1.get("nextCursor").asText(), a));
        assertThat(ids(p2.get("items"), "id")).containsExactly(b.id());
        assertThat(p2.get("nextCursor").isNull()).isTrue();
        assertThat(p2.get("items").get(0).get("isFollowing").asBoolean()).isTrue();    // a follows b
        assertThat(p1.get("items").get(0).get("isFollowing").asBoolean()).isFalse();   // a does not follow d

        JsonNode following = json(getAs("/api/v1/users/" + a.id() + "/following", d));
        assertThat(ids(following.get("items"), "id")).containsExactly(b.id());
        getAs("/api/v1/users/999999999/followers", a).andExpect(status().isNotFound());
        getAs("/api/v1/users/" + a.id() + "/followers?cursor=garbage", a).andExpect(status().isBadRequest());
    }

    @Test
    void socialStats_countsAndViewerFlag() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin(), c = users.registerAndLogin();
        follow(b, a.id()); follow(c, a.id()); follow(a, b.id());
        post(a, "stat post 1"); long gone = post(a, "stat post 2");
        mvc.perform(delete("/api/v1/posts/" + gone).header("Authorization", a.bearer())).andExpect(status().isNoContent());

        getAs("/api/v1/users/" + a.id() + "/social-stats", b).andExpect(status().isOk())
                .andExpect(jsonPath("$.followers").value(2))
                .andExpect(jsonPath("$.following").value(1))
                .andExpect(jsonPath("$.posts").value(1))                    // deleted post not counted
                .andExpect(jsonPath("$.viewer.isFollowing").value(true));
        getAs("/api/v1/users/" + a.id() + "/social-stats", a)
                .andExpect(jsonPath("$.viewer.isFollowing").value(false));
        getAs("/api/v1/users/999999999/social-stats", a).andExpect(status().isNotFound());
    }

    // ---------- following feed ----------
    @Test
    void followingFeed_followeesAndOwnPostsOnly_andRespondsToUnfollowAndDelete() throws Exception {
        TestUser a = users.registerAndLogin(), b = users.registerAndLogin(), c = users.registerAndLogin();
        follow(a, b.id());

        long pa = post(a, "mine"), pb = post(b, "followed"), pc = post(c, "stranger"), pb2 = post(b, "followed 2");

        List<Long> feed = ids(json(getAs("/api/v1/feed/following", a).andExpect(status().isOk())).get("items"), "id");
        assertThat(feed).containsExactly(pb2, pb, pa);               // newest first, own post included, stranger absent
        assertThat(feed).doesNotContain(pc);

        mvc.perform(delete("/api/v1/posts/" + pb2).header("Authorization", b.bearer())).andExpect(status().isNoContent());
        assertThat(ids(json(getAs("/api/v1/feed/following", a)).get("items"), "id")).containsExactly(pb, pa);

        unfollow(a, b.id()).andExpect(status().isNoContent());       // fan-out-on-read: effect is immediate
        assertThat(ids(json(getAs("/api/v1/feed/following", a)).get("items"), "id")).containsExactly(pa);
    }

    @Test
    void followingFeed_emptyForBrandNewUser_andPagesWithoutRepeats() throws Exception {
        TestUser lonely = users.registerAndLogin();
        getAs("/api/v1/feed/following", lonely).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.nextCursor").doesNotExist());

        TestUser a = users.registerAndLogin(), b = users.registerAndLogin();
        follow(a, b.id());
        List<Long> created = new ArrayList<>();
        for (int i = 0; i < 5; i++) created.add(post(i % 2 == 0 ? a : b, "page " + i));

        List<Long> seen = new ArrayList<>();
        String cursor = null;
        do {
            JsonNode body = json(getAs("/api/v1/feed/following?limit=2" + (cursor == null ? "" : "&cursor=" + cursor), a));
            seen.addAll(ids(body.get("items"), "id"));
            cursor = body.get("nextCursor").isNull() ? null : body.get("nextCursor").asText();
        } while (cursor != null);

        Collections.reverse(created);
        assertThat(seen).containsExactlyElementsOf(created);         // no repeats, no skips, correct order
    }
}