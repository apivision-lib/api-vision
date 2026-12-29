package io.github.apivisionlib.apivision;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

/** An application with Spring Security and its default rules. */
@SpringBootTest(classes = ApiVisionAutoConfigurationTests.TestApp.class,
        properties = {"spring.security.user.name=tester", "spring.security.user.password=test-only"})
@AutoConfigureMockMvc
class ApiVisionSecurityTests {

    @Autowired
    private MockMvc mvc;

    @Test
    void keepsTheApplicationsOwnProtection() throws Exception {
        mvc.perform(get("/api/anything").header("Accept", "application/json")).andExpect(status().isUnauthorized());
    }

    @Test
    void asksToLogInForTheWorkspaceAndSpec() throws Exception {
        mvc.perform(get("/apivision/index.html")).andExpect(redirectedUrl("/apivision/login.html"));
        mvc.perform(get("/apivision/config.json")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs.yaml")).andExpect(status().isUnauthorized());
        mvc.perform(get("/apivision/login.html")).andExpect(status().isOk());
        mvc.perform(get("/apivision/options.json")).andExpect(jsonPath("$.token").exists());
    }

    @Test
    void usesTheApplicationsUsers() throws Exception {
        mvc.perform(formLogin("/apivision/login").user("tester").password("wrong"))
                .andExpect(status().isUnauthorized());
        MockHttpSession session = (MockHttpSession) mvc
                .perform(formLogin("/apivision/login").user("tester").password("test-only"))
                .andExpect(status().isNoContent())
                .andReturn().getRequest().getSession(false);
        mvc.perform(get("/apivision/config.json").session(session)).andExpect(jsonPath("$.login").value(true));
        mvc.perform(get("/v3/api-docs").with(httpBasic("tester", "test-only"))).andExpect(status().isOk());
    }

    @Test
    void refusesALogInWithoutTheCsrfToken() throws Exception {
        mvc.perform(post("/apivision/login").param("username", "tester").param("password", "test-only"))
                .andExpect(status().is4xxClientError());
    }
}
