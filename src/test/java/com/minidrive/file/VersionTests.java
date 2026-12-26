package com.minidrive.file;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.minidrive.chunk.ChunkService;
import com.minidrive.chunk.Sha256;
import com.minidrive.user.LoggedInUser;
import com.minidrive.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "storage.folder=target/test-data")
@AutoConfigureMockMvc
@Transactional
class VersionTests {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private ChunkService chunkService;
    @Autowired
    private FileService fileService;

    private LoggedInUser riya;
    private LoggedInUser amit;

    @BeforeEach
    void createUsers() {
        riya = createUser("riya-version@example.com");
        amit = createUser("amit-version@example.com");
    }

    @Test
    void downloadJoinsTheChunksInOrder() throws Exception {
        long fileId = save(null, 0, "sales.csv", "one,", "two,", "one,");

        download(riya, fileId, 1)
                .andExpect(status().isOk())
                .andExpect(content().string("one,two,one,"))
                .andExpect(header().longValue("Content-Length", 12))
                .andExpect(header().string("Content-Disposition",
                        startsWith("attachment;")));
    }

    @Test
    void emptyFileCanBeDownloaded() throws Exception {
        long fileId = save(null, 0, "empty.txt");
        download(riya, fileId, 1).andExpect(status().isOk()).andExpect(content().string(""));
    }

    @Test
    void restoreMakesANewVersion() throws Exception {
        long fileId = save(null, 0, "sales.csv", "one");
        save(fileId, 1, "sales.csv", "two");
        save(fileId, 2, "sales.csv", "three");

        restore(riya, fileId, 1).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(4));
        // A double click must not make version 5.
        restore(riya, fileId, 1).andExpect(jsonPath("$.version").value(4));

        download(riya, fileId, 4).andExpect(content().string("one"));
        download(riya, fileId, 3).andExpect(content().string("three"));
        mvc.perform(get("/api/files/" + fileId).with(user(riya)))
                .andExpect(jsonPath("$.versions.length()").value(4))
                .andExpect(jsonPath("$.versions[0].version").value(4));
    }

    @Test
    void anotherUsersFileAndUnknownVersionGet404() throws Exception {
        long fileId = save(null, 0, "sales.csv", "one");

        mvc.perform(get("/api/files/" + fileId).with(user(amit))).andExpect(status().isNotFound());
        download(amit, fileId, 1).andExpect(status().isNotFound());
        restore(amit, fileId, 1).andExpect(status().isNotFound());
        download(riya, fileId, 2).andExpect(status().isNotFound());
        restore(riya, fileId, 2).andExpect(status().isNotFound());
    }

    private LoggedInUser createUser(String email) {
        users.create(email, "not-a-real-hash");
        return users.findByEmail(email).orElseThrow();
    }

    /** Saves each text as one chunk of Riya's file. */
    private long save(Long fileId, int baseVersion, String name, String... texts) throws IOException {
        List<String> hashes = new ArrayList<>();
        for (String text : texts) {
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            String hash = Sha256.hash(bytes);
            chunkService.save(riya.getId(), hash, bytes);
            hashes.add(hash);
        }
        CompleteRequest request = new CompleteRequest(fileId, null, baseVersion, name, hashes);
        return fileService.complete(riya.getId(), request).fileId();
    }

    private ResultActions download(LoggedInUser reader, long fileId, int version) throws Exception {
        return mvc.perform(get("/api/files/{id}/versions/{n}/download", fileId, version).with(user(reader)));
    }

    private ResultActions restore(LoggedInUser sender, long fileId, int version) throws Exception {
        return mvc.perform(post("/api/files/{id}/versions/{n}/restore", fileId, version)
                .with(user(sender)).with(csrf()));
    }
}
