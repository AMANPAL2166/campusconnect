package com.campusconnect.images;

import com.campusconnect.common.storage.OrphanImageCleaner;
import com.campusconnect.common.storage.InMemoryFileStorage;
import com.campusconnect.support.IntegrationTest;
import com.campusconnect.support.TestImages;
import com.campusconnect.support.TestUsers;
import com.campusconnect.support.TestUsers.TestUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@IntegrationTest
class ImageApiIT {

    private static final String BASE = "http://img.test/bucket";    // application-test.yml

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired JdbcTemplate jdbc;
    @Autowired InMemoryFileStorage storage;
    @Autowired OrphanImageCleaner cleaner;

    TestUsers users;

    @BeforeEach
    void setUp() { users = new TestUsers(mvc, om); }

    // ---------- helpers ----------
    private MockMultipartFile data(Map<String, Object> body) throws Exception {
        return new MockMultipartFile("data", "", "application/json", om.writeValueAsBytes(body));
    }
    private static MockMultipartFile image(byte[] bytes, String filename, String type) {
        return new MockMultipartFile("image", filename, type, bytes);
    }
    private ResultActions postWithImage(TestUser u, Map<String, Object> body, MockMultipartFile img) throws Exception {
        MockMultipartHttpServletRequestBuilder b = multipart("/api/v1/posts").file(data(body));
        if (img != null) b.file(img);
        return mvc.perform(b.header("Authorization", u.bearer()));
    }
    private ResultActions putAvatar(TestUser u, MockMultipartFile img) throws Exception {
        MockMultipartHttpServletRequestBuilder b = multipart(HttpMethod.PUT, "/api/v1/users/me/avatar");
        if (img != null) b.file(img);
        return mvc.perform(b.header("Authorization", u.bearer()));
    }
    private ResultActions getAs(String url, TestUser u) throws Exception {
        return mvc.perform(get(url).header("Authorization", u.bearer()));
    }
    private JsonNode json(ResultActions r) throws Exception { return om.readTree(r.andReturn().getResponse().getContentAsString()); }
    private static String keyOf(String url) { return url.substring(BASE.length() + 1); }
    private static Map<String, Object> body(String content) { return Map.of("type", "IDEA", "content", content); }
    private int postCount(String content) { return jdbc.queryForObject("SELECT COUNT(*) FROM posts WHERE content = ?", Integer.class, content); }
    private String unique(String prefix) { return prefix + "-" + UUID.randomUUID(); }

    // ---------- posts ----------
    @Test
    void postWithPng_isStoredUnderRandomKey_andUrlIsReturned() throws Exception {
        TestUser u = users.registerAndLogin();
        JsonNode post = json(postWithImage(u, body("with picture"), image(TestImages.png(300, 200), "holiday-secret-name.png", "image/png"))
                .andExpect(status().isCreated()));

        String url = post.get("imageUrl").asText();
        String key = keyOf(url);
        assertThat(url).startsWith(BASE + "/posts/").endsWith(".png").doesNotContain("holiday");   // client filename never used
        assertThat(storage.get(key).contentType()).isEqualTo("image/png");
        assertThat(jdbc.queryForObject("SELECT image_key FROM posts WHERE id = ?", String.class, post.get("id").asLong())).isEqualTo(key);

        getAs("/api/v1/posts/" + post.get("id").asLong(), u).andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(url));
    }

    @Test
    void jpegUpload_isReEncoded_andMetadataNeverReachesStorage() throws Exception {
        TestUser u = users.registerAndLogin();
        byte[] withSecret = TestImages.jpegWithComment(TestImages.jpeg(120, 80), "SECRET-GPS-12.34N");
        JsonNode post = json(postWithImage(u, body("jpeg"), image(withSecret, "p.jpg", "image/jpeg")).andExpect(status().isCreated()));

        var stored = storage.get(keyOf(post.get("imageUrl").asText()));
        assertThat(stored.contentType()).isEqualTo("image/jpeg");
        assertThat(new String(stored.bytes(), StandardCharsets.ISO_8859_1)).doesNotContain("SECRET-GPS");
    }

    @Test
    void largeImage_isShrunkToAtMost1600() throws Exception {
        TestUser u = users.registerAndLogin();
        JsonNode post = json(postWithImage(u, body("big"), image(TestImages.png(3000, 2000), "big.png", "image/png"))
                .andExpect(status().isCreated()));
        BufferedImage stored = ImageIO.read(new ByteArrayInputStream(storage.get(keyOf(post.get("imageUrl").asText())).bytes()));
        assertThat(Math.max(stored.getWidth(), stored.getHeight())).isEqualTo(1600);
    }

    @Test
    void multipartWithoutImage_works_andImageUrlIsNull() throws Exception {
        TestUser u = users.registerAndLogin();
        postWithImage(u, body("text only"), null).andExpect(status().isCreated()).andExpect(jsonPath("$.imageUrl").value(nullValue()));
    }

    @Test
    void htmlDisguisedAsPng_is415_nothingStored_noPostCreated() throws Exception {
        TestUser u = users.registerAndLogin();
        String content = unique("spoof");
        Set<String> before = storage.keys();
        postWithImage(u, body(content), image("<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8), "evil.png", "image/png"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        assertThat(postCount(content)).isZero();
        assertThat(storage.keys()).isSubsetOf(before);               // no new object appeared
    }

    @Test
    void imageOver2MB_is413() throws Exception {
        TestUser u = users.registerAndLogin();
        postWithImage(u, body(unique("huge")), image(new byte[2 * 1024 * 1024 + 1], "huge.png", "image/png"))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"));
    }

    @Test
    void corruptImage_andEmptyImage_are400() throws Exception {
        TestUser u = users.registerAndLogin();
        byte[] fake = new byte[100];
        Arrays.fill(fake, (byte) 9);
        System.arraycopy(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}, 0, fake, 0, 8);
        postWithImage(u, body(unique("corrupt")), image(fake, "c.png", "image/png"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IMAGE"));
        postWithImage(u, body(unique("empty")), image(new byte[0], "e.png", "image/png"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IMAGE"));
    }

    @Test
    void invalidDataPart_is400_beforeAnythingIsUploaded() throws Exception {
        TestUser u = users.registerAndLogin();
        Set<String> before = storage.keys();
        postWithImage(u, Map.of("type", "IDEA", "content", "  "), image(TestImages.png(50, 50), "a.png", "image/png"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        postWithImage(u, Map.of("type", "IDEA", "content", "hi", "requiredSkills", List.of("java")), image(TestImages.png(50, 50), "a.png", "image/png"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SKILLS_REQUIRE_COLLAB"));
        assertThat(storage.keys()).isSubsetOf(before);
    }

    @Test
    void storageOutage_is502_andNoPostRowIsCreated() throws Exception {
        TestUser u = users.registerAndLogin();
        String content = unique("outage");
        storage.failPuts(true);
        try {
            postWithImage(u, body(content), image(TestImages.png(50, 50), "a.png", "image/png"))
                    .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("STORAGE_UNAVAILABLE"));
        } finally {
            storage.failPuts(false);
        }
        assertThat(postCount(content)).isZero();                     // "a dangling file is cheaper than a post pointing to nothing"
    }

    @Test
    void dbStepFails_afterUpload_uploadedObjectIsCleanedUp() throws Exception {
        TestUser u = users.registerAndLogin();
        Set<String> before = storage.keys();
        // collab OK, so the upload happens; the invalid skill then fails INSIDE the transaction.
        postWithImage(u, Map.of("type", "PROJECT", "content", unique("rollback"), "collabOpen", true, "requiredSkills", List.of("bad;skill")),
                image(TestImages.png(60, 60), "a.png", "image/png"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SKILL"));
        Set<String> leaked = new HashSet<>(storage.keys());
        leaked.removeAll(before);
        assertThat(leaked).isEmpty();
    }

    @Test
    void deletingAPost_removesItsImageAfterCommit() throws Exception {
        TestUser u = users.registerAndLogin();
        JsonNode post = json(postWithImage(u, body("delete me"), image(TestImages.png(80, 80), "a.png", "image/png")).andExpect(status().isCreated()));
        String key = keyOf(post.get("imageUrl").asText());
        assertThat(storage.exists(key)).isTrue();

        mvc.perform(delete("/api/v1/posts/" + post.get("id").asLong()).header("Authorization", u.bearer())).andExpect(status().isNoContent());
        await().atMost(5, SECONDS).until(() -> !storage.exists(key));    // async, after commit
    }

    @Test
    void unauthenticated_is401() throws Exception {
        mvc.perform(multipart("/api/v1/posts").file(data(body("x")))).andExpect(status().isUnauthorized());
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/users/me/avatar").file(image(TestImages.png(10, 10), "a.png", "image/png")))
                .andExpect(status().isUnauthorized());
    }

    // ---------- avatars ----------
    @Test
    void avatar_setReplaceRemove_andOldObjectsAreCleanedUp() throws Exception {
        TestUser u = users.registerAndLogin(), other = users.registerAndLogin();

        JsonNode first = json(putAvatar(u, image(TestImages.png(800, 600), "me.png", "image/png")).andExpect(status().isOk()));
        String key1 = keyOf(first.get("avatarUrl").asText());
        assertThat(key1).startsWith("avatars/");
        BufferedImage stored = ImageIO.read(new ByteArrayInputStream(storage.get(key1).bytes()));
        assertThat(Math.max(stored.getWidth(), stored.getHeight())).isLessThanOrEqualTo(512);

        JsonNode second = json(putAvatar(u, image(TestImages.jpeg(200, 200), "me2.jpg", "image/jpeg")).andExpect(status().isOk()));
        String url2 = second.get("avatarUrl").asText(), key2 = keyOf(url2);
        assertThat(key2).isNotEqualTo(key1).endsWith(".jpg");
        await().atMost(5, SECONDS).until(() -> !storage.exists(key1));   // replaced avatar is deleted after commit
        assertThat(storage.exists(key2)).isTrue();

        getAs("/api/v1/users/" + u.id(), other).andExpect(jsonPath("$.avatarUrl").value(url2));
        String postBody = mvc.perform(post("/api/v1/posts").header("Authorization", u.bearer())
                        .contentType("application/json").content(om.writeValueAsString(body("avatar on card"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(om.readTree(postBody).get("author").get("avatarUrl").asText()).isEqualTo(url2);

        mvc.perform(delete("/api/v1/users/me/avatar").header("Authorization", u.bearer())).andExpect(status().isNoContent());
        await().atMost(5, SECONDS).until(() -> !storage.exists(key2));
        getAs("/api/v1/users/" + u.id(), other).andExpect(jsonPath("$.avatarUrl").value(nullValue()));
        mvc.perform(delete("/api/v1/users/me/avatar").header("Authorization", u.bearer())).andExpect(status().isNoContent());   // idempotent
    }

    @Test
    void avatar_missingOrBadFile_is400or415() throws Exception {
        TestUser u = users.registerAndLogin();
        putAvatar(u, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IMAGE"));
        putAvatar(u, image("not an image".getBytes(StandardCharsets.UTF_8), "a.png", "image/png")).andExpect(status().isUnsupportedMediaType());
        putAvatar(u, image(new byte[2 * 1024 * 1024 + 1], "a.png", "image/png")).andExpect(status().isPayloadTooLarge());
    }

    // ---------- orphan cleanup ----------
    @Test
    void orphanCleaner_removesOnlyOldAndUnreferencedObjects() throws Exception {
        TestUser u = users.registerAndLogin();
        Instant old = Instant.now().minus(48, ChronoUnit.HOURS);

        String usedByPost = keyOf(json(postWithImage(u, body("keep me"), image(TestImages.png(40, 40), "a.png", "image/png"))
                .andExpect(status().isCreated())).get("imageUrl").asText());
        String usedByAvatar = keyOf(json(putAvatar(u, image(TestImages.png(40, 40), "a.png", "image/png")).andExpect(status().isOk())).get("avatarUrl").asText());

        JsonNode deletedPost = json(postWithImage(u, body("soft deleted behind our back"), image(TestImages.png(40, 40), "a.png", "image/png"))
                .andExpect(status().isCreated()));
        String ofDeletedPost = keyOf(deletedPost.get("imageUrl").asText());
        jdbc.update("UPDATE posts SET deleted_at = NOW(6) WHERE id = ?", deletedPost.get("id").asLong());   // no event: simulates a lost delete

        String orphan = "posts/orphan-" + UUID.randomUUID() + ".png", fresh = "posts/fresh-" + UUID.randomUUID() + ".png";
        storage.put(orphan, new byte[]{1}, "image/png");
        storage.put(fresh, new byte[]{1}, "image/png");
        for (String k : List.of(usedByPost, usedByAvatar, ofDeletedPost, orphan)) storage.backdate(k, old);   // `fresh` stays new

        int removed = cleaner.run(Instant.now());

        assertThat(removed).isGreaterThanOrEqualTo(2);
        assertThat(storage.exists(orphan)).isFalse();                 // old + unreferenced
        assertThat(storage.exists(ofDeletedPost)).isFalse();          // old + only a soft-deleted post uses it
        assertThat(storage.exists(fresh)).isTrue();                   // unreferenced but inside the grace period
        assertThat(storage.exists(usedByPost)).isTrue();              // old but live
        assertThat(storage.exists(usedByAvatar)).isTrue();
    }
}