package com.minidrive.trash;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.minidrive.chunk.ChunkRepository;
import com.minidrive.chunk.ChunkService;
import com.minidrive.chunk.Sha256;
import com.minidrive.cleanup.CleanupService;
import com.minidrive.file.CompleteRequest;
import com.minidrive.file.FileService;
import com.minidrive.folder.FolderRepository;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "storage.folder=target/test-data")
@AutoConfigureMockMvc
@Transactional
class TrashTests {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private FolderRepository folders;
    @Autowired
    private ChunkRepository chunks;
    @Autowired
    private ChunkService chunkService;
    @Autowired
    private FileService fileService;
    @Autowired
    private CleanupService cleanupService;
    @Autowired
    private JdbcClient jdbc;

    private LoggedInUser riya;
    private LoggedInUser amit;

    @BeforeEach
    void createUsers() {
        users.create("riya-trash@example.com", "not-a-real-hash");
        users.create("amit-trash@example.com", "not-a-real-hash");
        riya = users.findByEmail("riya-trash@example.com").orElseThrow();
        amit = users.findByEmail("amit-trash@example.com").orElseThrow();
    }

    @Test
    void trashedFileCanComeBack() throws Exception {
        long fileId = save(riya, null, "sales.csv", "one");
        send(riya, delete("/api/files/" + fileId)).andExpect(status().isNoContent());

        mvc.perform(get("/api/trash").with(user(riya))).andExpect(jsonPath("$[0].name").value("sales.csv"));
        mvc.perform(get("/api/trash").with(user(amit))).andExpect(jsonPath("$.length()").value(0));
        send(amit, post("/api/trash/" + fileId + "/restore")).andExpect(status().isNotFound());

        send(riya, post("/api/trash/" + fileId + "/restore")).andExpect(status().isNoContent());
        download(riya, fileId).andExpect(content().string("one"));
    }

    @Test
    void deleteForeverNeedsTheOwnerAndTheTrash() throws Exception {
        long fileId = save(riya, null, "sales.csv", "one");
        send(riya, delete("/api/trash/" + fileId)).andExpect(status().isNotFound()); // not in the trash

        send(riya, delete("/api/files/" + fileId));
        send(amit, delete("/api/trash/" + fileId)).andExpect(status().isNotFound());
        send(riya, delete("/api/trash/" + fileId)).andExpect(status().isNoContent());
        mvc.perform(get("/api/trash").with(user(riya))).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void cleanupKeepsChunksThatAnotherFileNeeds() throws Exception {
        long first = save(riya, null, "first.csv", "shared trash test", "only in first");
        long second = save(riya, null, "second.csv", "shared trash test");
        long amits = save(amit, null, "amit.csv", "shared trash test");

        deleteForever(riya, first);
        assertThat(chunks.sumUploadedBytes(riya.getId())).isEqualTo("shared trash test".length());
        makeAllChunksOld();
        cleanupService.cleanUp(24);

        assertThat(chunkExists("only in first")).isFalse();
        download(riya, second).andExpect(content().string("shared trash test"));
        download(amit, amits).andExpect(content().string("shared trash test"));

        // The deleted chunk can be uploaded again and gets a new place in storage.
        long again = save(riya, null, "again.csv", "only in first");
        cleanupService.cleanUp(24);
        download(riya, again).andExpect(content().string("only in first"));
    }

    @Test
    void cleanupKeepsChunksOfARunningUpload() throws Exception {
        saveChunk(riya, "still uploading");
        cleanupService.cleanUp(24);
        assertThat(chunkExists("still uploading")).isTrue();
    }

    @Test
    void cleanupRemovesOnlyOldDemoAccounts() {
        users.createDemo("demo-old@demo.invalid", "not-a-real-hash");
        users.createDemo("demo-new@demo.invalid", "not-a-real-hash");
        jdbc.sql("""
                UPDATE users SET created_at = now() - interval '25 hours'
                WHERE email IN ('demo-old@demo.invalid', 'riya-trash@example.com')
                """).update();

        cleanupService.cleanUp(24);

        assertThat(users.findByEmail("demo-old@demo.invalid")).isEmpty();
        assertThat(users.findByEmail("demo-new@demo.invalid")).isPresent();
        assertThat(users.findByEmail("riya-trash@example.com")).isPresent();
    }

    @Test
    void deletedFolderPutsAllItsFilesInTheTrash() throws Exception {
        long reports = folders.create(riya.getId(), null, "Reports");
        long december = folders.create(riya.getId(), reports, "December");
        save(riya, reports, "a.csv", "one");
        long deepFile = save(riya, december, "b.csv", "two");
        save(riya, null, "top.csv", "three");

        send(amit, delete("/api/folders/" + reports)).andExpect(status().isNotFound());
        send(riya, delete("/api/folders/" + reports)).andExpect(status().isNoContent());

        mvc.perform(get("/api/trash").with(user(riya))).andExpect(jsonPath("$.length()").value(2));
        send(riya, post("/api/trash/" + deepFile + "/restore"));
        mvc.perform(get("/api/files").with(user(riya)))
                .andExpect(jsonPath("$.folders.length()").value(0))
                .andExpect(jsonPath("$.files[0].name").value("b.csv"))
                .andExpect(jsonPath("$.files[1].name").value("top.csv"));
    }

    @Test
    void folderCanBeRenamedByItsOwner() throws Exception {
        long reports = folders.create(riya.getId(), null, "Reports");

        rename(amit, reports, "Mine").andExpect(status().isNotFound());
        rename(riya, reports, "a/b").andExpect(status().isBadRequest());
        rename(riya, reports, "Sales").andExpect(status().isNoContent());
        mvc.perform(get("/api/files").with(user(riya))).andExpect(jsonPath("$.folders[0].name").value("Sales"));
    }

    // One test each for the name conflicts: PostgreSQL stops the transaction after the error.
    @Test
    void renameToAUsedNameGets409() throws Exception {
        folders.create(riya.getId(), null, "Sales");
        long reports = folders.create(riya.getId(), null, "Reports");
        rename(riya, reports, "Sales").andExpect(status().isConflict());
    }

    @Test
    void restoreToAUsedNameGets409() throws Exception {
        long old = save(riya, null, "sales.csv", "one");
        send(riya, delete("/api/files/" + old));
        save(riya, null, "sales.csv", "two");
        send(riya, post("/api/trash/" + old + "/restore"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NAME_TAKEN"));
    }

    private String saveChunk(LoggedInUser owner, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        String hash = Sha256.hash(bytes);
        chunkService.save(owner.getId(), hash, bytes);
        return hash;
    }

    /** Each text becomes one chunk of the file. */
    private long save(LoggedInUser owner, Long folderId, String name, String... texts) throws IOException {
        List<String> hashes = new ArrayList<>();
        for (String text : texts) {
            hashes.add(saveChunk(owner, text));
        }
        CompleteRequest request = new CompleteRequest(null, folderId, 0, name, hashes);
        return fileService.complete(owner.getId(), request).fileId();
    }

    private void deleteForever(LoggedInUser owner, long fileId) throws Exception {
        send(owner, delete("/api/files/" + fileId));
        send(owner, delete("/api/trash/" + fileId)).andExpect(status().isNoContent());
    }

    private void makeAllChunksOld() {
        jdbc.sql("UPDATE chunks SET last_used_at = now() - interval '25 hours'").update();
    }

    private boolean chunkExists(String text) {
        String hash = Sha256.hash(text.getBytes(StandardCharsets.UTF_8));
        return jdbc.sql("SELECT count(*) FROM chunks WHERE hash = :hash")
                .param("hash", hash).query(Integer.class).single() == 1;
    }

    private ResultActions send(LoggedInUser sender, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(user(sender)).with(csrf()));
    }

    private ResultActions rename(LoggedInUser sender, long folderId, String name) throws Exception {
        return send(sender, patch("/api/folders/" + folderId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"%s\"}".formatted(name)));
    }

    private ResultActions download(LoggedInUser reader, long fileId) throws Exception {
        return mvc.perform(get("/api/files/" + fileId + "/versions/1/download").with(user(reader)));
    }
}
