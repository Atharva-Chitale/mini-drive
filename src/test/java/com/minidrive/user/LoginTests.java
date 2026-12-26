package com.minidrive.user;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// @Transactional undoes every database change after each test.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoginTests {

    private static final String EMAIL = "riya-test@example.com";
    private static final String PASSWORD = "sales-2026";

    @Autowired
    private MockMvc mvc;

    @Test
    void loggedOutRequestGets401() throws Exception {
        mvc.perform(get("/api/files")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void signupLoginAndLogoutWork() throws Exception {
        signup(EMAIL, PASSWORD).andExpect(status().isCreated());

        MockHttpSession session = new MockHttpSession();
        login("RIYA-test@example.com", PASSWORD, session).andExpect(status().isNoContent());

        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(EMAIL));

        mvc.perform(post("/api/logout").session(session).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordAndUnknownEmailGet401() throws Exception {
        signup(EMAIL, PASSWORD);

        login(EMAIL, "wrong-password", new MockHttpSession()).andExpect(status().isUnauthorized());
        login("nobody@example.com", PASSWORD, new MockHttpSession()).andExpect(status().isUnauthorized());
    }

    @Test
    void badSignupGets400() throws Exception {
        signup("not-an-email", PASSWORD).andExpect(status().isBadRequest());
        signup(EMAIL, "short").andExpect(status().isBadRequest());
        // 40 letters, but 80 bytes
        signup(EMAIL, "é".repeat(40)).andExpect(status().isBadRequest());
    }

    @Test
    void sameEmailTwiceGets409() throws Exception {
        signup(EMAIL, PASSWORD).andExpect(status().isCreated());
        signup("Riya-Test@example.com", PASSWORD).andExpect(status().isConflict());
    }

    @Test
    void requestWithoutCsrfTokenGets403() throws Exception {
        mvc.perform(post("/api/login").param("email", EMAIL).param("password", PASSWORD))
                .andExpect(status().isForbidden());
    }

    private ResultActions signup(String email, String password) throws Exception {
        String json = """
                {"email": "%s", "password": "%s"}
                """.formatted(email, password);
        return mvc.perform(post("/api/signup").with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions login(String email, String password, MockHttpSession session) throws Exception {
        return mvc.perform(post("/api/login").session(session).with(csrf())
                .param("email", email)
                .param("password", password));
    }
}
