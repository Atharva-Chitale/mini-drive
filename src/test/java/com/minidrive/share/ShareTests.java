package com.minidrive.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.minidrive.chunk.ChunkService;
import com.minidrive.chunk.Sha256;
import com.minidrive.file.CompleteRequest;
import com.minidrive.file.FileService;
import com.minidrive.user.LoggedInUser;
import com.minidrive.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Riya owns sales.csv with the chunks "one" and "two". Amit is the other person. */
@SpringBootTest(properties = "storage.folder=target/test-data")
@AutoConfigureMockMvc
@Transactional
class ShareTests {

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
    private String one;
    private String two;
    private long fileId;

    @BeforeEach
    void saveRiyasFile() throws IOException {
        users.create("riya-share@example.com", "not-a-real-hash");
        users.create("amit-share@example.com", "not-a-real-hash");
        riya = users.findByEmail("riya-share@example.com").orElseThrow();
        amit = users.findByEmail("amit-share@example.com").orElseThrow();
        one = saveChunk(riya, "one");
        two = saveChunk(riya, "two");
        fileId = fileService.complete(riya.getId(),
                new CompleteRequest(null, null, 0, "sales.csv", List.of(one, two))).fileId();
    }

    @Test
    void strangerGets404Everywhere() throws Exception {
        String file = "/api/files/" + fileId;
        send(amit, get(file)).andExpect(status().isNotFound());
        send(amit, get(file + "/versions/1/download")).andExpect(status().isNotFound());
        send(amit, get(file + "/shares")).andExpect(status().isNotFound());
        share(amit, "amit-share@example.com", true).andExpect(status().isNotFound());
        saveVersion(amit, 1, one).andExpect(status().isNotFound());
        assertThat(chunkService.findMissing(amit.getId(), fileId, List.of(one))).containsExactly(one);
    }

    @Test
    void viewerCanOpenButNotChange() throws Exception {
        share(riya, "Amit-Share@example.com", false).andExpect(status().isNoContent());

        send(amit, get("/api/shared"))
                .andExpect(jsonPath("$[0].name").value("sales.csv"))
                .andExpect(jsonPath("$[0].ownerEmail").value("riya-share@example.com"));
        send(amit, get("/api/files/" + fileId))
                .andExpect(jsonPath("$.owned").value(false))
                .andExpect(jsonPath("$.canEdit").value(false));
        send(amit, get("/api/files/" + fileId + "/versions/1/download")).andExpect(content().string("onetwo"));

        saveVersion(amit, 1, saveChunk(amit, "new")).andExpect(status().isNotFound());
        send(amit, post("/api/files/" + fileId + "/versions/1/restore")).andExpect(status().isNotFound());
        assertOnlyOwnerActionsAreBlocked();
        assertThat(chunkService.findMissing(amit.getId(), fileId, List.of(one))).containsExactly(one);
    }

    @Test
    void editorSendsOnlyTheChangedChunk() throws Exception {
        share(riya, "amit-share@example.com", true);
        String changed = Sha256.hash("changed".getBytes(StandardCharsets.UTF_8));

        assertThat(chunkService.findMissing(amit.getId(), fileId, List.of(one, changed)))
                .containsExactly(changed);
        // Only for this file. For a new file Amit must send everything.
        assertThat(chunkService.findMissing(amit.getId(), null, List.of(one))).containsExactly(one);

        saveChunk(amit, "changed");
        saveVersion(amit, 1, one, changed).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        send(riya, get("/api/files/" + fileId + "/versions/2/download"))
                .andExpect(content().string("onechanged"));
        send(riya, get("/api/files/" + fileId))
                .andExpect(jsonPath("$.versions[0].savedBy").value("amit-share@example.com"));

        // Riya can build on Amit's chunk without sending it.
        saveVersion(riya, 2, changed).andExpect(status().isOk());
        // Amit started from version 2, but Riya has already saved version 3.
        saveVersion(amit, 2, one).andExpect(status().isConflict());
        assertOnlyOwnerActionsAreBlocked();
    }

    @Test
    void editorCannotUseChunksOfAnotherFile() throws Exception {
        share(riya, "amit-share@example.com", true);
        String secret = saveChunk(riya, "secret");
        assertThat(chunkService.findMissing(amit.getId(), fileId, List.of(secret))).containsExactly(secret);
        saveVersion(amit, 1, secret)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CHUNKS_MISSING"));
    }

    @Test
    void sharingCanBeChangedAndStopped() throws Exception {
        share(riya, "amit-share@example.com", true);
        share(riya, "amit-share@example.com", false);
        send(riya, get("/api/files/" + fileId + "/shares"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].canEdit").value(false));

        send(riya, get("/api/files")).andExpect(jsonPath("$.files[0].sharedWith").value(1));

        send(riya, delete("/api/files/" + fileId + "/shares/" + amit.getId())).andExpect(status().isNoContent());
        send(amit, get("/api/files/" + fileId)).andExpect(status().isNotFound());
        send(amit, get("/api/shared")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void trashedFileIsHiddenFromOthersUntilItIsRestored() throws Exception {
        share(riya, "amit-share@example.com", true);
        send(riya, delete("/api/files/" + fileId));
        send(amit, get("/api/files/" + fileId + "/versions/1/download")).andExpect(status().isNotFound());
        saveVersion(amit, 1, one).andExpect(status().isNotFound());
        send(amit, get("/api/trash")).andExpect(jsonPath("$.length()").value(0));

        send(riya, post("/api/trash/" + fileId + "/restore"));
        send(amit, get("/api/files/" + fileId)).andExpect(status().isOk());
    }

    @Test
    void wrongEmailsAreRefused() throws Exception {
        share(riya, "nobody-share@example.com", false)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("NO_SUCH_USER"));
        share(riya, "riya-share@example.com", false)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("OWN_EMAIL"));
        share(riya, "not an email", false).andExpect(status().isBadRequest());
    }

    private void assertOnlyOwnerActionsAreBlocked() throws Exception {
        String file = "/api/files/" + fileId;
        send(amit, delete(file)).andExpect(status().isNotFound());
        send(amit, get(file + "/shares")).andExpect(status().isNotFound());
        share(amit, "riya-share@example.com", true).andExpect(status().isNotFound());
        send(amit, delete(file + "/shares/" + amit.getId())).andExpect(status().isNotFound());
    }

    private String saveChunk(LoggedInUser owner, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        String hash = Sha256.hash(bytes);
        chunkService.save(owner.getId(), hash, bytes);
        return hash;
    }

    private ResultActions saveVersion(LoggedInUser sender, int baseVersion, String... hashes) throws Exception {
        return sendJson(sender, "/api/files/complete", """
                {"fileId": %d, "baseVersion": %d, "name": "sales.csv", "hashes": ["%s"]}
                """.formatted(fileId, baseVersion, String.join("\", \"", hashes)));
    }

    private ResultActions share(LoggedInUser sender, String email, boolean canEdit) throws Exception {
        return sendJson(sender, "/api/files/" + fileId + "/shares", """
                {"email": "%s", "canEdit": %b}
                """.formatted(email, canEdit));
    }

    private ResultActions sendJson(LoggedInUser sender, String url, String json) throws Exception {
        return send(sender, post(url).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions send(LoggedInUser sender, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(user(sender)).with(csrf()));
    }
}
