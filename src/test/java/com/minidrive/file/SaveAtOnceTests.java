package com.minidrive.file;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.minidrive.ApiException;
import com.minidrive.chunk.ChunkService;
import com.minidrive.chunk.Sha256;
import com.minidrive.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

// Not @Transactional: every thread needs its own real transaction. So we clean up ourselves.
@SpringBootTest(properties = "storage.folder=target/test-data")
class SaveAtOnceTests {

    private static final String EMAIL = "save-at-once-test@example.com";
    private static final byte[] CHUNK = "save at once test chunk".getBytes(StandardCharsets.UTF_8);
    private static final String HASH = Sha256.hash(CHUNK);

    @Autowired
    private UserRepository users;
    @Autowired
    private ChunkService chunkService;
    @Autowired
    private FileService fileService;
    @Autowired
    private JdbcClient jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM users WHERE email = :email").param("email", EMAIL).update();
        jdbc.sql("DELETE FROM chunks WHERE hash = :hash").param("hash", HASH).update();
    }

    @Test
    void only1Of10SavesWorks() throws Exception {
        users.create(EMAIL, "not-a-real-hash");
        long userId = users.findByEmail(EMAIL).orElseThrow().getId();
        chunkService.save(userId, HASH, CHUNK);
        long fileId = fileService.complete(userId, request(null, 0, 1)).fileId();

        List<Callable<String>> saves = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            int copies = i + 2; // so every save has different content
            saves.add(() -> save(userId, request(fileId, 1, copies)));
        }

        List<String> results = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(10)) {
            for (Future<String> result : threads.invokeAll(saves)) {
                results.add(result.get());
            }
        }

        assertThat(Collections.frequency(results, "saved")).isEqualTo(1);
        assertThat(Collections.frequency(results, "NEWER_VERSION")).isEqualTo(9);
    }

    private String save(long userId, CompleteRequest request) {
        try {
            fileService.complete(userId, request);
            return "saved";
        } catch (ApiException e) {
            return e.getMessage();
        }
    }

    private CompleteRequest request(Long fileId, int baseVersion, int copies) {
        return new CompleteRequest(fileId, null, baseVersion, "sales.csv", Collections.nCopies(copies, HASH));
    }
}
