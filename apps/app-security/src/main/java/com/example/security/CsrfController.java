package com.example.security;

import java.util.Map;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Gives API clients the token they must send with the log in and with every change. */
@RestController
class CsrfController {

    @GetMapping("/auth/csrf")
    Map<String, String> csrf(CsrfToken token) {
        return token == null ? Map.of() : Map.of("header", token.getHeaderName(), "token", token.getToken());
    }
}
