package io.github.apivisionlib.apivision;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"spring.application.name=orders-service", "spring.autoconfigure.exclude="
        + "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration,"
        + "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration,"
        + "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration,"
        + "org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration"})
@AutoConfigureMockMvc
class ApiVisionAutoConfigurationTests {

    @SpringBootApplication
    static class TestApp {
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void redirectsToTheUiAndServesItsAssets() throws Exception {
        mvc.perform(get("/apivision")).andExpect(redirectedUrl("/apivision/index.html"));
        mvc.perform(get("/apivision/index.html")).andExpect(status().isOk());
        mvc.perform(get("/apivision/app.js")).andExpect(status().isOk());
    }

    @Test
    void tellsTheUiWhereTheSpecIs() throws Exception {
        mvc.perform(get("/apivision/config.json")).andExpect(jsonPath("$.specUrl").value("/v3/api-docs"))
                .andExpect(jsonPath("$.login").value(false))
                .andExpect(jsonPath("$.name").value("orders-service"))
                .andExpect(jsonPath("$.graphqlPath").doesNotExist())
                .andExpect(jsonPath("$.wsdlPaths").doesNotExist());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void doesNotShipSwaggerUi() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isNotFound());
    }
}
