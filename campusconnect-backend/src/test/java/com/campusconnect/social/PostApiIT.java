package com.campusconnect.social;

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

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@IntegrationTest
class PostApiIT {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;

    TestUsers users;

    @BeforeEach
    void setUp() { users = new TestUsers(mvc, om); }

    // ---------- helpers ----------
    private ResultActions getAs(String url, TestUser u) throws Exception {
        return mvc.perform(get(url).header("Authorization", u.bearer()));
    }
    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b,
                               TestUser u, Object body) throws Exception {
        return mvc.perform(b.header("Authorization", u.bearer()).contentType(APPLICATION_JSON)
                .content(om.writeValueAsString(body)));
    }
    private ResultActions createPost(TestUser u, Map<String, Object> body) throws Exception {
        return send(post("/api/v1/posts"), u, body);
    }
    private long createPostId(TestUser u, String content) throws Exception {
        String json = createPost(u, Map.of("type", "IDEA", "content", content))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return om.readTree(json).get("id").asLong();
    }
    private ResultActions deleteAs(long id, TestUser u) throws Exception {
        return mvc.perform(delete("/api/v1/posts/" + id).header("Authorization", u.bearer()));
    }
    private JsonNode json(ResultActions r) throws Exception {
        return om.readTree(r.andReturn().getResponse().getContentAsString());
    }

    // ---------- create ----------
    @Test
    void create_returns201WithLocation_andAuthorComesFromTheToken() throws Exception {
        TestUser me = users.registerAndLogin();
        TestUser other = users.registerAndLogin();

        // the client tries to post "as" someone else: the extra field must be ignored
        Map<String, Object> body = new HashMap<>(Map.of("type", "QUESTION", "content", "  How does BCrypt work?  "));
        body.put("authorId", other.id());

        createPost(me, body).andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/v1/posts/")))
                .andExpect(jsonPath("$.author.id").value(me.id()))
                .andExpect(jsonPath("$.content").value("How does BCrypt work?"))     // trimmed
                .andExpect(jsonPath("$.collab").value(nullValue()))
                .andExpect(jsonPath("$.viewer.isAuthor").value(true));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM posts WHERE author_id = ?", Integer.class, other.id())).isZero();
    }

    @Test
    void create_collabPost_normalizesAndSortsRequiredSkills() throws Exception {
        TestUser me = users.registerAndLogin();
        createPost(me, Map.of("type", "PROJECT", "content", "Need a React dev", "collabOpen", true,
                "requiredSkills", List.of("Spring  Boot", "React", "react")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.collab.status").value("OPEN"))
                .andExpect(jsonPath("$.collab.requiredSkills.length()").value(2))
                .andExpect(jsonPath("$.collab.requiredSkills[0]").value("react"))
                .andExpect(jsonPath("$.collab.requiredSkills[1]").value("spring boot"));
    }

    @Test
    void create_validationErrors() throws Exception {
        TestUser me = users.registerAndLogin();
        createPost(me, Map.of("type", "IDEA", "content", "   ")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        createPost(me, Map.of("type", "IDEA", "content", "x".repeat(2001))).andExpect(status().isBadRequest());
        createPost(me, Map.of("content", "no type")).andExpect(status().isBadRequest());
        createPost(me, Map.of("type", "BANANA", "content", "hi")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        createPost(me, Map.of("type", "IDEA", "content", "hi", "requiredSkills", List.of("java")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SKILLS_REQUIRE_COLLAB"));

        List<String> eleven = new ArrayList<>();
        for (int i = 0; i < 11; i++) eleven.add("skill" + i);
        createPost(me, Map.of("type", "IDEA", "content", "hi", "collabOpen", true, "requiredSkills", eleven))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void unauthenticated_isRejected() throws Exception {
        mvc.perform(post("/api/v1/posts").contentType(APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/feed/campus")).andExpect(status().isUnauthorized());
    }

    // ---------- read / delete ----------
    @Test
    void get_unknownPost_is404() throws Exception {
        getAs("/api/v1/posts/999999999", users.registerAndLogin())
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void delete_onlyAuthorOrAdmin_andSecondDeleteIs404_andPostDisappears() throws Exception {
        TestUser author = users.registerAndLogin();
        TestUser stranger = users.registerAndLogin();
        long id = createPostId(author, "to be deleted");

        deleteAs(id, stranger).andExpect(status().isForbidden());                 // IDOR guard (public resource: 403)
        getAs("/api/v1/posts/" + id, stranger).andExpect(status().isOk());        // still there

        deleteAs(id, author).andExpect(status().isNoContent());
        deleteAs(id, author).andExpect(status().isNotFound());                    // already gone
        getAs("/api/v1/posts/" + id, stranger).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM posts WHERE id = ? AND deleted_at IS NOT NULL",
                Integer.class, id)).isEqualTo(1);                                  // soft delete: row still exists
    }

    @Test
    void admin_canDeleteAnyPost() throws Exception {
        TestUser author = users.registerAndLogin();
        TestUser adminUser = users.registerAndLogin();
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", adminUser.id());
        TestUser admin = users.login(adminUser.email());                           // fresh JWT carries ADMIN

        deleteAs(createPostId(author, "moderated"), admin).andExpect(status().isNoContent());
    }

    // ---------- collab status ----------
    @Test
    void collabStatus_authorCanClose_othersForbidden_nonCollabRejected() throws Exception {
        TestUser author = users.registerAndLogin();
        TestUser other = users.registerAndLogin();
        long collab = om.readTree(createPost(author, Map.of("type", "PROJECT", "content", "team?", "collabOpen", true))
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        long plain = createPostId(author, "just an idea");

        send(put("/api/v1/posts/" + collab + "/collab-status"), other, Map.of("status", "CLOSED"))
                .andExpect(status().isForbidden());
        send(put("/api/v1/posts/" + collab + "/collab-status"), author, Map.of("status", "CLOSED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.collab.status").value("CLOSED"));
        getAs("/api/v1/posts/" + collab, other).andExpect(jsonPath("$.collab.status").value("CLOSED"));
        send(put("/api/v1/posts/" + plain + "/collab-status"), author, Map.of("status", "OPEN"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_A_COLLAB_POST"));
    }

    // ---------- feeds ----------
    @Test
    void campusFeed_pagingThroughEverything_neverRepeatsOrSkips_andHidesDeleted() throws Exception {
        TestUser a = users.registerAndLogin();
        List<Long> mine = new ArrayList<>();
        for (int i = 0; i < 25; i++) mine.add(createPostId(a, "paging " + i));
        long deleted = mine.remove(7);
        deleteAs(deleted, a).andExpect(status().isNoContent());

        List<Long> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            JsonNode body = json(getAs("/api/v1/feed/campus?limit=10" + (cursor == null ? "" : "&cursor=" + cursor), a)
                    .andExpect(status().isOk()));
            for (JsonNode item : body.get("items")) seen.add(item.get("id").asLong());
            cursor = body.get("nextCursor").isNull() ? null : body.get("nextCursor").asText();
            pages++;
        } while (cursor != null && pages < 200);

        assertThat(seen).doesNotHaveDuplicates().isSortedAccordingTo(Comparator.<Long>reverseOrder());
        assertThat(seen).containsAll(mine).doesNotContain(deleted);
        assertThat(pages).isGreaterThan(2);
    }

    @Test
    void newPostArrivingBetweenPages_doesNotShiftOrDuplicateTheNextPage() throws Exception {
        TestUser a = users.registerAndLogin();
        for (int i = 0; i < 6; i++) createPostId(a, "stable " + i);

        JsonNode page1 = json(getAs("/api/v1/feed/campus?limit=3", a).andExpect(status().isOk()));
        long lastOfPage1 = page1.get("items").get(2).get("id").asLong();
        long fresh = createPostId(a, "arrived while scrolling");                      // offset pagination would shift here

        JsonNode page2 = json(getAs("/api/v1/feed/campus?limit=3&cursor=" + page1.get("nextCursor").asText(), a));
        for (JsonNode item : page2.get("items")) {
            assertThat(item.get("id").asLong()).isLessThan(lastOfPage1).isNotEqualTo(fresh);
        }
    }

    @Test
    void badCursorAndBadLimit_are400() throws Exception {
        TestUser a = users.registerAndLogin();
        getAs("/api/v1/feed/campus?cursor=not-a-cursor", a).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
        getAs("/api/v1/feed/campus?limit=0", a).andExpect(status().isBadRequest());
        getAs("/api/v1/feed/campus?limit=51", a).andExpect(status().isBadRequest());
        getAs("/api/v1/feed/campus?limit=abc", a).andExpect(status().isBadRequest());
    }

    @Test
    void userPosts_onlyThatAuthor_unknownUser404() throws Exception {
        TestUser a = users.registerAndLogin();
        TestUser b = users.registerAndLogin();
        long pa = createPostId(a, "from a");
        long pb = createPostId(b, "from b");

        JsonNode items = json(getAs("/api/v1/users/" + a.id() + "/posts", b).andExpect(status().isOk())).get("items");
        List<Long> ids = new ArrayList<>();
        items.forEach(n -> ids.add(n.get("id").asLong()));
        assertThat(ids).contains(pa).doesNotContain(pb);
        getAs("/api/v1/users/999999999/posts", a).andExpect(status().isNotFound());
    }

    // ---------- the N+1 proof ----------
    @Test
    void feedPage_runsAFixedNumberOfStatements_notOnePerPost() throws Exception {
        List<TestUser> authors = new ArrayList<>();
        for (int i = 0; i < 10; i++) authors.add(users.registerAndLogin());
        for (int i = 0; i < 10; i++) {                                   // 20 posts, 10 different authors
            createPostId(authors.get(i), "n+1 a " + i);
            if (i == 9) {
                createPost(authors.get(i), Map.of("type", "PROJECT", "content", "n+1 collab", "collabOpen", true,
                        "requiredSkills", List.of("java", "react"))).andExpect(status().isCreated());
            } else {
                createPostId(authors.get(i), "n+1 b " + i);
            }
        }

        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        JsonNode items = json(getAs("/api/v1/feed/campus?limit=20", authors.get(0)).andExpect(status().isOk())).get("items");

        Set<Long> authorIds = new HashSet<>();
        items.forEach(n -> authorIds.add(n.get("author").get("id").asLong()));
        assertThat(items.size()).isEqualTo(20);
        assertThat(authorIds).hasSize(10);
        // posts + authors + post_skills + skill names + like counts + comment counts + liked-by-me = 7.
        // An N+1 version would be 1 + 20 + ... so the guard still means something.
        // 7 base queries + 1 for collab request status (that page contains a collaboration post) = 8. N+1 would be 20+.
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(9);
    }
}