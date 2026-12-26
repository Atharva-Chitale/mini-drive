package com.minidrive.folder;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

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
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "storage.folder=target/test-data")
@AutoConfigureMockMvc
@Transactional
class FolderTests {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private FolderRepository folders;
    @Autowired
    private FileService fileService;

    private LoggedInUser riya;
    private LoggedInUser amit;

    @BeforeEach
    void createUsers() {
        riya = createUser("riya-folder@example.com");
        amit = createUser("amit-folder@example.com");
    }

    @Test
    void folderShowsItsPathAndContents() throws Exception {
        long reports = folders.create(riya.getId(), null, "Reports");
        long december = folders.create(riya.getId(), reports, "December");
        createEmptyFile(riya, december, "sales.csv");
        createEmptyFile(riya, null, "sales.csv"); // same name is fine in another folder

        mvc.perform(get("/api/files").with(user(riya)))
                .andExpect(jsonPath("$.path.length()").value(0))
                .andExpect(jsonPath("$.folders[0].name").value("Reports"))
                .andExpect(jsonPath("$.files.length()").value(1));
        mvc.perform(get("/api/files").param("folderId", "" + december).with(user(riya)))
                .andExpect(jsonPath("$.path[0].name").value("Reports"))
                .andExpect(jsonPath("$.path[1].name").value("December"))
                .andExpect(jsonPath("$.files[0].folderName").value("December"));
    }

    @Test
    void sameFolderNameTwiceGets409() throws Exception {
        createFolder(riya, null, "Reports").andExpect(status().isCreated());
        createFolder(riya, null, "Reports").andExpect(status().isConflict());
    }

    @Test
    void anotherUsersFolderGets404() throws Exception {
        long reports = folders.create(riya.getId(), null, "Reports");

        mvc.perform(get("/api/files").param("folderId", "" + reports).with(user(amit)))
                .andExpect(status().isNotFound());
        createFolder(amit, reports, "Mine").andExpect(status().isNotFound());
        mvc.perform(post("/api/files/complete").with(user(amit)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"folderId\": %d, \"baseVersion\": 0, \"name\": \"a.txt\", \"hashes\": []}"
                        .formatted(reports)))
                .andExpect(status().isNotFound());
    }

    @Test
    void searchLooksInAllFoldersOfThisUserOnly() throws Exception {
        long reports = folders.create(riya.getId(), null, "Reports");
        createEmptyFile(riya, reports, "Sales_2026.csv");
        createEmptyFile(riya, null, "notes.txt");
        createEmptyFile(amit, null, "sales.csv");

        search("sALES").andExpect(jsonPath("$.files.length()").value(1))
                .andExpect(jsonPath("$.files[0].folderName").value("Reports"));
        search("_").andExpect(jsonPath("$.files.length()").value(1)); // not "any character"
        search("%").andExpect(jsonPath("$.files.length()").value(0));
    }

    @Test
    void trashedFileIsGoneAndItsNameIsFree() throws Exception {
        long fileId = createEmptyFile(riya, null, "sales.csv");

        moveToTrash(amit, fileId).andExpect(status().isNotFound());
        moveToTrash(riya, fileId).andExpect(status().isNoContent());
        moveToTrash(riya, fileId).andExpect(status().isNotFound());

        mvc.perform(get("/api/files/" + fileId).with(user(riya))).andExpect(status().isNotFound());
        createEmptyFile(riya, null, "sales.csv");
    }

    private LoggedInUser createUser(String email) {
        users.create(email, "not-a-real-hash");
        return users.findByEmail(email).orElseThrow();
    }

    private long createEmptyFile(LoggedInUser owner, Long folderId, String name) {
        CompleteRequest request = new CompleteRequest(null, folderId, 0, name, List.of());
        return fileService.complete(owner.getId(), request).fileId();
    }

    private ResultActions createFolder(LoggedInUser owner, Long parentId, String name) throws Exception {
        return mvc.perform(post("/api/folders").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"parentId\": %s, \"name\": \"%s\"}".formatted(parentId, name)));
    }

    private ResultActions moveToTrash(LoggedInUser owner, long fileId) throws Exception {
        return mvc.perform(delete("/api/files/" + fileId).with(user(owner)).with(csrf()));
    }

    private ResultActions search(String text) throws Exception {
        return mvc.perform(get("/api/files").param("q", text).with(user(riya)));
    }
}
