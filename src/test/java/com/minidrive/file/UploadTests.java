package com.minidrive.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

import com.jayway.jsonpath.JsonPath;
import com.minidrive.chunk.Sha256;
import com.minidrive.user.LoggedInUser;
import com.minidrive.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "storage.folder=target/test-data")
@AutoConfigureMockMvc
@Transactional
class UploadTests {

    private static final byte[] FIRST = "first chunk".getBytes(StandardCharsets.UTF_8);
    private static final byte[] SECOND = "second chunk".getBytes(StandardCharsets.UTF_8);
    private static final String FIRST_HASH = Sha256.hash(FIRST);
    private static final String SECOND_HASH = Sha256.hash(SECOND);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private JdbcClient jdbc;

    private LoggedInUser riya;
    private LoggedInUser amit;

    @BeforeEach
    void createUsers() {
        riya = createUser("riya-upload@example.com");
        amit = createUser("amit-upload@example.com");
    }

    @Test
    void checkReturnsOnlyWhatIsLeft() throws Exception {
        sendChunk(riya, FIRST_HASH, FIRST).andExpect(status().isNoContent());

        // The upload stopped here. Trying again asks only for the second chunk.
        check(riya, FIRST_HASH, SECOND_HASH, SECOND_HASH)
                .andExpect(jsonPath("$.missing.length()").value(1))
                .andExpect(jsonPath("$.missing[0]").value(SECOND_HASH));
    }

    @Test
    void newFileAndNewVersionAreSaved() throws Exception {
        sendChunk(riya, FIRST_HASH, FIRST);
        sendChunk(riya, SECOND_HASH, SECOND);

        long fileId = createFile(riya, "sales.csv", FIRST_HASH);
        complete(riya, fileId, 1, "sales.csv", SECOND_HASH, FIRST_HASH, SECOND_HASH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));

        mvc.perform(get("/api/files").with(user(riya)))
                .andExpect(jsonPath("$.files[0].name").value("sales.csv"))
                .andExpect(jsonPath("$.files[0].latestVersion").value(2))
                .andExpect(jsonPath("$.files[0].sizeBytes").value(2 * SECOND.length + FIRST.length));

        List<String> savedOrder = jdbc.sql("""
                SELECT chunk_hash FROM version_chunks vc
                JOIN file_versions v ON v.id = vc.version_id
                WHERE v.file_id = :fileId AND v.version_no = 2 ORDER BY position
                """).param("fileId", fileId).query(String.class).list();
        assertThat(savedOrder).containsExactly(SECOND_HASH, FIRST_HASH, SECOND_HASH);
    }

    @Test
    void wrongHashGets400AndSavesNothing() throws Exception {
        sendChunk(riya, SECOND_HASH, FIRST).andExpect(status().isBadRequest());
        sendChunk(riya, "not-a-hash", FIRST).andExpect(status().isBadRequest());

        check(riya, FIRST_HASH, SECOND_HASH).andExpect(jsonPath("$.missing.length()").value(2));
        assertThat(countChunks()).isZero();
    }

    @Test
    void chunkOver1MbGets413() throws Exception {
        byte[] biggest = new byte[1024 * 1024];
        byte[] tooBig = new byte[1024 * 1024 + 1];
        sendChunk(riya, Sha256.hash(biggest), biggest).andExpect(status().isNoContent());
        sendChunk(riya, Sha256.hash(tooBig), tooBig).andExpect(status().isContentTooLarge());
    }

    @Test
    void anotherUsersHashIsUseless() throws Exception {
        sendChunk(riya, FIRST_HASH, FIRST);

        check(amit, FIRST_HASH).andExpect(jsonPath("$.missing[0]").value(FIRST_HASH));
        complete(amit, null, 0, "stolen.csv", FIRST_HASH)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CHUNKS_MISSING"));
    }

    @Test
    void sameChunkFromTwoUsersIsStoredOnce() throws Exception {
        sendChunk(riya, FIRST_HASH, FIRST);
        sendChunk(amit, FIRST_HASH, FIRST).andExpect(status().isNoContent());

        assertThat(countChunks()).isEqualTo(1);
        complete(amit, null, 0, "sales.csv", FIRST_HASH).andExpect(status().isOk());
    }

    @Test
    void sameCompleteTwiceMakesOneVersion() throws Exception {
        sendChunk(riya, FIRST_HASH, FIRST);
        sendChunk(riya, SECOND_HASH, SECOND);
        long fileId = createFile(riya, "sales.csv", FIRST_HASH);

        complete(riya, fileId, 1, "sales.csv", SECOND_HASH).andExpect(jsonPath("$.version").value(2));
        complete(riya, fileId, 1, "sales.csv", SECOND_HASH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void oldBaseVersionGets409() throws Exception {
        sendChunk(riya, FIRST_HASH, FIRST);
        sendChunk(riya, SECOND_HASH, SECOND);
        long fileId = createFile(riya, "sales.csv", FIRST_HASH);
        complete(riya, fileId, 1, "sales.csv", SECOND_HASH);

        complete(riya, fileId, 1, "sales.csv", FIRST_HASH, SECOND_HASH)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NEWER_VERSION"));
    }

    @Test
    void anotherUsersFileGets404() throws Exception {
        sendChunk(riya, FIRST_HASH, FIRST);
        sendChunk(amit, SECOND_HASH, SECOND);
        long fileId = createFile(riya, "sales.csv", FIRST_HASH);

        complete(amit, fileId, 1, "sales.csv", SECOND_HASH).andExpect(status().isNotFound());
        mvc.perform(get("/api/files").with(user(amit))).andExpect(jsonPath("$.files.length()").value(0));
    }

    @Test
    void emptyFileWorks() throws Exception {
        check(riya).andExpect(jsonPath("$.missing.length()").value(0));
        createFile(riya, "empty.txt");
    }

    @Test
    void badNamesGet400() throws Exception {
        complete(riya, null, 0, " ").andExpect(status().isBadRequest());
        complete(riya, null, 0, "../sales.csv").andExpect(status().isBadRequest());
    }

    // Keep this last call in its own test: PostgreSQL stops the transaction after the error.
    @Test
    void sameNameTwiceGets409() throws Exception {
        createFile(riya, "sales.csv");
        complete(riya, null, 0, "sales.csv")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NAME_TAKEN"));
    }

    private LoggedInUser createUser(String email) {
        users.create(email, "not-a-real-hash");
        return users.findByEmail(email).orElseThrow();
    }

    private long createFile(LoggedInUser owner, String name, String... hashes) throws Exception {
        String json = complete(owner, null, 0, name, hashes)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.<Number>read(json, "$.fileId").longValue();
    }

    private ResultActions sendChunk(LoggedInUser sender, String hash, byte[] bytes) throws Exception {
        return mvc.perform(put("/api/chunks/" + hash).with(user(sender)).with(csrf())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .content(bytes));
    }

    private ResultActions check(LoggedInUser sender, String... hashes) throws Exception {
        return postJson(sender, "/api/chunks/check", "{\"hashes\": %s}".formatted(toJson(hashes)));
    }

    private ResultActions complete(LoggedInUser sender, Long fileId, int baseVersion,
                                   String name, String... hashes) throws Exception {
        return postJson(sender, "/api/files/complete", """
                {"fileId": %s, "baseVersion": %d, "name": "%s", "hashes": %s}
                """.formatted(fileId, baseVersion, name, toJson(hashes)));
    }

    private ResultActions postJson(LoggedInUser sender, String url, String json) throws Exception {
        return mvc.perform(post(url).with(user(sender)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private String toJson(String... hashes) {
        return List.of(hashes).stream()
                .map(hash -> "\"" + hash + "\"")
                .collect(Collectors.joining(",", "[", "]"));
    }

    private int countChunks() {
        return jdbc.sql("SELECT count(*) FROM chunks WHERE hash IN (:hashes)")
                .param("hashes", List.of(FIRST_HASH, SECOND_HASH))
                .query(Integer.class)
                .single();
    }
}
