package io.github.apivisionlib.apivision;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.ws.wsdl.WsdlDefinition;
import org.springframework.ws.wsdl.wsdl11.SimpleWsdl11Definition;

@SpringBootTest(properties = {"spring.autoconfigure.exclude="
        + "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration,"
        + "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration,"
        + "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration,"
        + "org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration"})
@AutoConfigureMockMvc
class ApiVisionSoapTests {

    @SpringBootApplication
    static class TestApp {

        @Bean
        WsdlDefinition orders() {
            return new SimpleWsdl11Definition(new ByteArrayResource("<definitions/>".getBytes()));
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void tellsTheUiWhereTheWsdlsAre() throws Exception {
        mvc.perform(get("/apivision/config.json")).andExpect(jsonPath("$.wsdlPaths[0]").value("/services/orders.wsdl"));
    }
}
