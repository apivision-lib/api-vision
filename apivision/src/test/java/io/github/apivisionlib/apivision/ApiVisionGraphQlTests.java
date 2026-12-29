package io.github.apivisionlib.apivision;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"spring.graphql.schema.locations=classpath:graphql-test/", "spring.autoconfigure.exclude="
        + "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration,"
        + "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration,"
        + "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration,"
        + "org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration"})
@AutoConfigureMockMvc
class ApiVisionGraphQlTests {

    @SpringBootApplication
    static class TestApp {
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void tellsTheUiWhereGraphQlIs() throws Exception {
        mvc.perform(get("/apivision/config.json")).andExpect(jsonPath("$.graphqlPath").value("/graphql"));
    }
}
