package com.minidrive.limit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import java.util.Random;

import com.jayway.jsonpath.JsonPath;
import com.minidrive.chunk.ChunkService;
import com.minidrive.chunk.Sha256;
import com.minidrive.file.CompleteRequest;
import com.minidrive.file.FileService;
import com.minidrive.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {"storage.folder=target/test-data", "limits.daily-mb=60"})
@AutoConfigureMockMvc
@Transactional
class LimitTests {

    private static final int MB = 1024 * 1024;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private ChunkService chunkService;
    @Autowired
    private FileService fileService;
    @Autowired
    private TrafficLimit trafficLimit;
    @Autowired
    private JdbcClient jdbc;

    private long userId;

    @BeforeEach
    void prepare() {
        jdbc.sql("DELETE FROM daily_traffic").update(); // undone after the test
        users.create("riya-limit@example.com", "not-a-real-hash");
        userId = users.findByEmail("riya-limit@example.com").orElseThrow().getId();
    }

    @Test
    void userCanStoreOnly50Mb() throws Exception {
        Random random = new Random(1);
        for (int i = 0; i < 50; i++) {
            saveRandomMb(random);
        }
        assertThatThrownBy(() -> saveRandomMb(random)).hasMessage("STORAGE_FULL");
    }

    @Test
    void fileCanHaveOnly25Mb() throws Exception {
        String hash = saveRandomMb(new Random(2));

        fileService.complete(userId, fileWithCopies("ok.bin", hash, 25));
        assertThatThrownBy(() -> fileService.complete(userId, fileWithCopies("big.bin", hash, 26)))
                .hasMessage("FILE_TOO_BIG");
    }

    @Test
    void siteStopsAtTheDailyLimit() {
        trafficLimit.add(40 * MB);
        assertThatThrownBy(() -> trafficLimit.add(21 * MB)).hasMessage("DAILY_LIMIT");
        trafficLimit.add(20 * MB); // exactly 60 is still fine
        assertThatThrownBy(() -> trafficLimit.add(1)).hasMessage("DAILY_LIMIT");
    }

    @Test
    void demoAccountCanLogIn() throws Exception {
        String json = mvc.perform(post("/api/demo").with(csrf()).header("CF-Connecting-IP", "192.0.2.1"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String email = JsonPath.read(json, "$.email");
        String password = JsonPath.read(json, "$.password");

        mvc.perform(post("/api/login").with(csrf()).param("email", email).param("password", password))
                .andExpect(status().isNoContent());
        boolean isDemo = jdbc.sql("SELECT is_demo FROM users WHERE email = :email")
                .param("email", email).query(Boolean.class).single();
        assertThat(isDemo).isTrue();
    }

    @Test
    void eleventhAccountInAnHourGets429() throws Exception {
        for (int i = 0; i < 10; i++) {
            demoFrom("192.0.2.2", 201);
        }
        demoFrom("192.0.2.2", 429);
        demoFrom("192.0.2.3", 201); // another visitor is not affected
    }

    private void demoFrom(String address, int expectedStatus) throws Exception {
        mvc.perform(post("/api/demo").with(csrf()).header("CF-Connecting-IP", address))
                .andExpect(status().is(expectedStatus));
    }

    private String saveRandomMb(Random random) throws Exception {
        byte[] bytes = new byte[MB];
        random.nextBytes(bytes);
        String hash = Sha256.hash(bytes);
        chunkService.save(userId, hash, bytes);
        return hash;
    }

    private CompleteRequest fileWithCopies(String name, String hash, int copies) {
        return new CompleteRequest(null, null, 0, name, Collections.nCopies(copies, hash));
    }
}
