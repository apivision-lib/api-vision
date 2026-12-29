package io.github.apivisionlib.apivision;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

/**
 * Puts the workspace and the OpenAPI document behind a log in, only when the application already uses
 * Spring Security and has users. Accounts are the application's own.
 *
 * <p>This must run after Spring Boot's security auto-configuration. Boot adds its default protection only
 * when no filter chain exists, so registering this chain first would leave the application's APIs open.
 */
@AutoConfiguration(afterName = {
        "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration",
        "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
        // The same classes under their Spring Boot 3 names.
        "org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration",
        "org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration"})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({SecurityFilterChain.class, HttpSecurity.class})
@ConditionalOnBean({SecurityFilterChain.class, UserDetailsService.class})
@ConditionalOnProperty(prefix = "apivision", name = {"enabled", "login.enabled"}, matchIfMissing = true)
@EnableConfigurationProperties(ApiVisionProperties.class)
public class ApiVisionSecurityAutoConfiguration {

    @Bean
    ApiVisionSecured apiVisionSecured() {
        return new ApiVisionSecured();
    }

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 100)
    SecurityFilterChain apiVisionSecurityFilterChain(HttpSecurity http, ApiVisionProperties properties,
            UserDetailsService users) throws Exception {
        String path = properties.getPath();
        String spec = properties.getSpecUrl();
        http.securityMatcher(path + "/**", spec, spec + "/**", spec + ".yaml")
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(path, path + "/", path + "/login.html", path + "/login.js",
                                path + "/ui.js", path + "/apivision.css", path + "/options.json")
                        .permitAll()
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage(path + "/login.html")
                        .loginProcessingUrl(path + "/login")
                        .successHandler((request, response, user) -> response.setStatus(HttpServletResponse.SC_NO_CONTENT))
                        .failureHandler((request, response, error) -> response.setStatus(HttpServletResponse.SC_UNAUTHORIZED))
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl(path + "/logout")
                        .logoutSuccessHandler((request, response, user) -> response.setStatus(HttpServletResponse.SC_NO_CONTENT)))
                .rememberMe(remember -> remember
                        .userDetailsService(users)
                        .rememberMeParameter("keep")
                        .rememberMeCookieName("apivision_remember")
                        .key(UUID.randomUUID().toString()))
                // Lets tools keep fetching the OpenAPI document with a username and password.
                .httpBasic(Customizer.withDefaults())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(
                        (request, response, error) -> askToLogIn(request, response, path)));
        return http.build();
    }

    /** Public: hands the log in page the CSRF token it must send back. */
    @Bean
    RouterFunction<ServerResponse> apiVisionSecurityRoutes(ApiVisionProperties properties, Environment environment) {
        return RouterFunctions.route()
                .GET(properties.getPath() + "/options.json", request -> {
                    Object attribute = request.servletRequest().getAttribute(CsrfToken.class.getName());
                    Map<String, String> body = new HashMap<>();
                    body.put("name", environment.getProperty("spring.application.name", ""));
                    if (attribute instanceof CsrfToken token) {
                        body.put("header", token.getHeaderName());
                        body.put("token", token.getToken());
                    }
                    return ServerResponse.ok().header("Cache-Control", "no-store").body(body);
                })
                .build();
    }

    private static void askToLogIn(HttpServletRequest request, HttpServletResponse response, String path)
            throws java.io.IOException {
        if (request.getRequestURI().endsWith("/index.html")) {
            response.sendRedirect(request.getContextPath() + path + "/login.html");
        } else {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        }
    }
}
