package com.campusconnect.search;

import com.campusconnect.common.pagination.Cursors;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@IntegrationTest
class SearchApiIT {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;

    TestUsers users;

    @BeforeEach
    void setUp() { users = new TestUsers(mvc, om); }

    // ---------- helpers ----------
    private static String token() { return UUID.randomUUID().toString().replace("-", "").substring(0, 12); }
    private static String marker()    { return "qz" + token(); }      // a unique "word" so tests never see each other's data
    private static String skillName() { return "sk" + token(); }
    private static String dept()      { return "Dept" + token(); }

    private ResultActions search(String kind, TestUser u, String... kv) throws Exception {
        MockHttpServletRequestBuilder b = get("/api/v1/search/" + kind).header("Authorization", u.bearer());
        for (int i = 0; i < kv.length; i += 2) b.param(kv[i], kv[i + 1]);       // .param(): no URL-encoding mistakes
        return mvc.perform(b);
    }
    private JsonNode body(ResultActions r) throws Exception { return om.readTree(r.andReturn().getResponse().getContentAsString()); }
    private List<Long> ids(JsonNode page) {
        List<Long> out = new ArrayList<>();
        page.get("items").forEach(n -> out.add(n.get("id").asLong()));
        return out;
    }
    private void setProfile(TestUser u, Map<String, Object> b) throws Exception {
        mvc.perform(put("/api/v1/users/me/profile").header("Authorization", u.bearer()).contentType(APPLICATION_JSON)
                .content(om.writeValueAsString(b))).andExpect(status().isOk());
    }
    private void setSkills(TestUser u, String... names) throws Exception {
        mvc.perform(put("/api/v1/users/me/skills").header("Authorization", u.bearer()).contentType(APPLICATION_JSON)
                .content(om.writeValueAsString(Map.of("skills", List.of(names), "interests", List.of())))).andExpect(status().isOk());
    }
    private long createPost(TestUser u, String type, String content, boolean collab, String... skills) throws Exception {
        Map<String, Object> b = new HashMap<>(Map.of("type", type, "content", content));
        if (collab) { b.put("collabOpen", true); b.put("requiredSkills", List.of(skills)); }
        String res = mvc.perform(post("/api/v1/posts").header("Authorization", u.bearer()).contentType(APPLICATION_JSON)
                .content(om.writeValueAsString(b))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return om.readTree(res).get("id").asLong();
    }
    /** Pages through a search until nextCursor is null. Returns all ids in order + the number of pages. */
    private record Walk(List<Long> ids, int pages, String firstCursor) {}
    private Walk walk(String kind, TestUser viewer, String limit, String... baseParams) throws Exception {
        List<Long> all = new ArrayList<>();
        String cursor = null, firstCursor = null;
        int pages = 0;
        do {
            List<String> kv = new ArrayList<>(List.of(baseParams));
            kv.addAll(List.of("limit", limit));
            if (cursor != null) kv.addAll(List.of("cursor", cursor));
            JsonNode page = body(search(kind, viewer, kv.toArray(new String[0])).andExpect(status().isOk()));
            all.addAll(ids(page));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asText();
            if (pages == 0) firstCursor = cursor;
            pages++;
        } while (cursor != null && pages < 50);
        return new Walk(all, pages, firstCursor);
    }

    // ---------- environment guard ----------
    @Test
    void mysqlIsConfiguredForTwoLetterWords() {
        Map<String, Object> row = jdbc.queryForMap("SHOW VARIABLES LIKE 'innodb_ft_min_token_size'");
        assertThat(row.get("Value")).isEqualTo("2");     // "Go", "JS", "ML" are searchable only with this
    }

    // ---------- people: skills / filters ----------
    @Test
    void people_skillsUseAndSemantics_newestFirst_andShowSkills() throws Exception {
        String s1 = skillName(), s2 = skillName();
        TestUser both = users.registerAndLogin(), first = users.registerAndLogin(),
                second = users.registerAndLogin(), viewer = users.registerAndLogin();
        setSkills(both, s1, s2); setSkills(first, s1); setSkills(second, s2);

        JsonNode and = body(search("people", viewer, "skills", s1 + "," + s2).andExpect(status().isOk()));
        assertThat(ids(and)).containsExactly(both.id());                         // AND, not OR
        assertThat(and.get("items").get(0).get("skills")).extracting(JsonNode::asText).containsExactlyInAnyOrder(s1, s2);
        assertThat(and.get("items").get(0).has("email")).isFalse();              // no private fields
        assertThat(ids(body(search("people", viewer, "skills", s1)))).containsExactly(first.id(), both.id());
    }

    @Test
    void people_unknownSkill_isAnEmptyPage_not400() throws Exception {
        search("people", users.registerAndLogin(), "skills", skillName()).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void people_skillNamesWithPlus_workWhenSentAsParams() throws Exception {
        TestUser dev = users.registerAndLogin(), viewer = users.registerAndLogin();
        setSkills(dev, "c++");
        assertThat(ids(body(search("people", viewer, "skills", "c++", "limit", "50")))).contains(dev.id());
    }

    @Test
    void people_departmentAndYear_narrowTheResult() throws Exception {
        String d = dept();
        TestUser y3 = users.registerAndLogin(), y2 = users.registerAndLogin(),
                elsewhere = users.registerAndLogin(), viewer = users.registerAndLogin();
        setProfile(y3, Map.of("displayName", "Dept Person", "department", d, "yearOfStudy", 3));
        setProfile(y2, Map.of("displayName", "Dept Person", "department", d, "yearOfStudy", 2));
        setProfile(elsewhere, Map.of("displayName", "Dept Person", "department", dept(), "yearOfStudy", 3));

        assertThat(ids(body(search("people", viewer, "department", d)))).containsExactly(y2.id(), y3.id());
        assertThat(ids(body(search("people", viewer, "department", d, "year", "3")))).containsExactly(y3.id());
    }

    @Test
    void people_suspendedUsers_areNotSearchable() throws Exception {
        String m = marker();
        TestUser a = users.registerAndLogin(), viewer = users.registerAndLogin();
        setProfile(a, Map.of("displayName", "Hidden Soon", "bio", "likes " + m));
        assertThat(ids(body(search("people", viewer, "q", m)))).containsExactly(a.id());

        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", a.id());
        assertThat(ids(body(search("people", viewer, "q", m)))).isEmpty();
    }

    // ---------- people: keyword ----------
    @Test
    void people_keyword_matchesBioAndName_prefixWorks_combinesWithFilters_andOperatorsAreHarmless() throws Exception {
        String m = marker();
        TestUser inBio = users.registerAndLogin(), inName = users.registerAndLogin(), viewer = users.registerAndLogin();
        setProfile(inBio, Map.of("displayName", "Test User", "bio", "builds " + m + " things"));
        setProfile(inName, Map.of("displayName", "Name " + m, "department", "CSE"));

        assertThat(ids(body(search("people", viewer, "q", m)))).containsExactlyInAnyOrder(inBio.id(), inName.id());
        assertThat(ids(body(search("people", viewer, "q", m.substring(0, 9))))).containsExactlyInAnyOrder(inBio.id(), inName.id());
        assertThat(ids(body(search("people", viewer, "q", m, "department", "CSE")))).containsExactly(inName.id());
        // raw MySQL would throw a syntax error on this. The sanitizer keeps only the word.
        assertThat(ids(body(search("people", viewer, "q", "\"" + m + "\" -(*) ~<> @x").andExpect(status().isOk()))))
                .containsExactlyInAnyOrder(inBio.id(), inName.id());
    }

    // ---------- people: validation ----------
    @Test
    void people_validation() throws Exception {
        TestUser u = users.registerAndLogin();
        search("people", u).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SEARCH_NEEDS_FILTER"));
        search("people", u, "q", "a").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        search("people", u, "q", "the of").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_QUERY"));
        search("people", u, "q", "+-*()").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_QUERY"));
        search("people", u, "year", "9").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        search("people", u, "skills", "a1,a2,a3,a4,a5,a6").andExpect(status().isBadRequest());
        search("people", u, "skills", "drop table;").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SKILL"));
        search("people", u, "department", dept(), "limit", "0").andExpect(status().isBadRequest());
        search("people", u, "department", dept(), "cursor", "garbage").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
    }

    @Test
    void search_requiresLogin() throws Exception {
        mvc.perform(get("/api/v1/search/people").param("department", "x")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/search/posts").param("collabOpen", "true")).andExpect(status().isUnauthorized());
    }

    // ---------- people: pagination ----------
    @Test
    void people_filterOnlyPaging_usesIdCursor_noRepeatsNoSkips() throws Exception {
        String d = dept();
        List<Long> created = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            TestUser u = users.registerAndLogin();
            setProfile(u, Map.of("displayName", "Pager " + i, "department", d));
            created.add(u.id());
        }
        Walk w = walk("people", users.registerAndLogin(), "2", "department", d);
        Collections.reverse(created);
        assertThat(w.ids()).containsExactlyElementsOf(created);
        assertThat(w.pages()).isEqualTo(3);
    }

    @Test
    void people_rankedPaging_usesOffsetCursor_noRepeats_andCursorKindsDoNotMix() throws Exception {
        String m = marker();
        Set<Long> created = new HashSet<>();
        for (int i = 0; i < 5; i++) {
            TestUser u = users.registerAndLogin();
            setProfile(u, Map.of("displayName", "Ranked " + i, "bio", "about " + m));
            created.add(u.id());
        }
        TestUser viewer = users.registerAndLogin();
        Walk w = walk("people", viewer, "2", "q", m);
        assertThat(w.ids()).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(created);   // order = relevance, so compare as a set
        assertThat(w.pages()).isEqualTo(3);

        search("people", viewer, "department", dept(), "cursor", w.firstCursor())      // offset cursor on an id-cursor request
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
        search("people", viewer, "q", m, "cursor", Cursors.encode(5))                  // id cursor on a keyword request
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
    }

    @Test
    void people_rankedSearch_isCappedAtTheTop50_evenWhenMoreMatch() throws Exception {
        String m = marker();
        jdbc.update("INSERT INTO users (email, password_hash, status) "
                + "WITH RECURSIVE n AS (SELECT 1 AS i UNION ALL SELECT i + 1 FROM n WHERE i < 60) "
                + "SELECT CONCAT('cap-', ?, '-', i, '@seed.local'), 'x', 'ACTIVE' FROM n", m);
        jdbc.update("INSERT INTO profiles (user_id, display_name, bio) "
                + "SELECT id, 'Cap Person', CONCAT('capped ', ?) FROM users WHERE email LIKE CONCAT('cap-', ?, '-%@seed.local')", m, m);

        Walk w = walk("people", users.registerAndLogin(), "20", "q", m);
        assertThat(w.ids()).hasSize(50).doesNotHaveDuplicates();                       // 60 match, only the top 50 are reachable
        assertThat(w.pages()).isEqualTo(3);                                             // 20 + 20 + 10, and the last page has no cursor
    }

    // ---------- posts ----------
    @Test
    void posts_keyword_ignoresStopwords_findsPrefix_skipsDeleted_andOperatorsAreHarmless() throws Exception {
        String m = marker();
        TestUser author = users.registerAndLogin(), viewer = users.registerAndLogin();
        long hit = createPost(author, "QUESTION", "How to learn " + m + " quickly", false);
        createPost(author, "IDEA", "unrelated words about nothing", false);
        long gone = createPost(author, "IDEA", "also mentions " + m, false);

        // "how" and "to" are InnoDB stopwords: sent as +how* +to* they would make the whole result EMPTY.
        assertThat(ids(body(search("posts", viewer, "q", "how to learn " + m)))).containsExactly(hit);
        assertThat(ids(body(search("posts", viewer, "q", m)))).containsExactlyInAnyOrder(hit, gone);

        mvc.perform(delete("/api/v1/posts/" + gone).header("Authorization", author.bearer())).andExpect(status().isNoContent());
        assertThat(ids(body(search("posts", viewer, "q", m)))).containsExactly(hit);                       // soft-deleted never appears
        assertThat(ids(body(search("posts", viewer, "q", m.substring(0, 9))))).containsExactly(hit);       // prefix
        assertThat(ids(body(search("posts", viewer, "q", "\"" + m + "\" -(*) ~<>").andExpect(status().isOk())))).containsExactly(hit);

        JsonNode card = body(search("posts", author, "q", m)).get("items").get(0);                         // same card shape as the feed
        assertThat(card.get("author").get("id").asLong()).isEqualTo(author.id());
        assertThat(card.get("viewer").get("isAuthor").asBoolean()).isTrue();
        assertThat(card.get("stats").get("likeCount").asLong()).isZero();
    }

    @Test
    void posts_typeNarrowsAKeywordSearch_butCannotSearchAlone() throws Exception {
        String m = marker();
        TestUser author = users.registerAndLogin(), viewer = users.registerAndLogin();
        long question = createPost(author, "QUESTION", "asking about " + m, false);
        createPost(author, "IDEA", "idea about " + m, false);

        assertThat(ids(body(search("posts", viewer, "q", m, "type", "QUESTION")))).containsExactly(question);
        search("posts", viewer, "type", "QUESTION").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SEARCH_NEEDS_FILTER"));                                // no index for type alone
        search("posts", viewer, "q", m, "type", "BANANA").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        search("posts", viewer, "collabOpen", "false").andExpect(status().isBadRequest());
    }

    @Test
    void posts_skillsUseAnd_andCollabOpenExcludesClosedPosts() throws Exception {
        String s1 = skillName(), s2 = skillName();
        TestUser author = users.registerAndLogin(), viewer = users.registerAndLogin();
        long both = createPost(author, "PROJECT", "needs both", true, s1, s2);
        long onlyOne = createPost(author, "PROJECT", "needs one", true, s1);
        long closed = createPost(author, "PROJECT", "closed later", true, s1, s2);
        mvc.perform(put("/api/v1/posts/" + closed + "/collab-status").header("Authorization", author.bearer())
                .contentType(APPLICATION_JSON).content("{\"status\":\"CLOSED\"}")).andExpect(status().isOk());

        assertThat(ids(body(search("posts", viewer, "skills", s1 + "," + s2)))).containsExactly(closed, both);
        assertThat(ids(body(search("posts", viewer, "skills", s1 + "," + s2, "collabOpen", "true")))).containsExactly(both);
        assertThat(ids(body(search("posts", viewer, "skills", s1, "collabOpen", "true")))).containsExactly(onlyOne, both);
        assertThat(ids(body(search("posts", viewer, "skills", skillName())))).isEmpty();                     // unknown skill
    }

    @Test
    void posts_filterOnlyPaging_noRepeatsNoSkips() throws Exception {
        String s = skillName();
        TestUser author = users.registerAndLogin();
        List<Long> created = new ArrayList<>();
        for (int i = 0; i < 5; i++) created.add(createPost(author, "PROJECT", "paging " + i, true, s));
        Walk w = walk("posts", users.registerAndLogin(), "2", "skills", s);
        Collections.reverse(created);
        assertThat(w.ids()).containsExactlyElementsOf(created);
        assertThat(w.pages()).isEqualTo(3);
    }

    @Test
    void posts_rankedPaging_noRepeats() throws Exception {
        String m = marker();
        TestUser author = users.registerAndLogin();
        Set<Long> created = new HashSet<>();
        for (int i = 0; i < 5; i++) created.add(createPost(author, "IDEA", "ranked " + i + " " + m, false));
        Walk w = walk("posts", users.registerAndLogin(), "2", "q", m);
        assertThat(w.ids()).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(created);
        assertThat(w.pages()).isEqualTo(3);
    }

    @Test
    void posts_aSearchPageRunsAFixedNumberOfStatements_notOnePerPost() throws Exception {
        String s = skillName();
        TestUser author = users.registerAndLogin(), viewer = users.registerAndLogin();
        for (int i = 0; i < 20; i++) createPost(author, "PROJECT", "n+1 search " + i, true, s);

        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        JsonNode page = body(search("posts", viewer, "skills", s, "limit", "20").andExpect(status().isOk()));

        assertThat(page.get("items").size()).isEqualTo(20);
        // skill lookup + findAllById + the 7-8 assembler queries = ~9. An N+1 version would be 20+.
        // (The id-search itself is plain JDBC and is not counted by Hibernate statistics.)
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(11);
    }
}