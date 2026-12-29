package com.example.security;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Log in for an application, switched by {@code app.security.enabled} (on unless set to false).
 *
 * <p>Sessions with CSRF protection, BCrypt passwords, a lock after repeated wrong passwords and
 * strict response headers. Nothing but the log in itself is reachable without a session.
 */
@Configuration(proxyBeanMethods = false)
public class AppSecurityConfiguration {

    private static final Logger log = LoggerFactory.getLogger(AppSecurityConfiguration.class);
    private static final int MIN_PASSWORD_LENGTH = 12;

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "app.security.enabled", havingValue = "true", matchIfMissing = true)
    @Import(CsrfController.class)
    static class Enabled {

        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(12);
        }

        @Bean
        UserDetailsService users(Environment environment, PasswordEncoder encoder) {
            String name = environment.getProperty("app.security.username", "admin");
            String password = environment.getProperty("app.security.password", "");
            if (password.isBlank()) {
                byte[] random = new byte[18];
                new SecureRandom().nextBytes(random);
                password = Base64.getUrlEncoder().encodeToString(random);
                log.warn("APP_PASSWORD is not set. Generated password for '{}': {}", name, password);
            } else if (password.length() < MIN_PASSWORD_LENGTH) {
                throw new IllegalStateException(
                        "app.security.password needs at least " + MIN_PASSWORD_LENGTH + " characters");
            }
            return new InMemoryUserDetailsManager(
                    User.withUsername(name).password(encoder.encode(password)).roles("USER").build());
        }

        @Bean
        LockingAuthenticationProvider authenticationProvider(UserDetailsService users, PasswordEncoder encoder,
                Environment environment) {
            return new LockingAuthenticationProvider(users, encoder,
                    environment.getProperty("app.security.max-attempts", Integer.class, 5),
                    environment.getProperty("app.security.lock-duration", Duration.class, Duration.ofMinutes(15)));
        }

        @Bean
        SecurityFilterChain applicationSecurity(HttpSecurity http) throws Exception {
            http.authorizeHttpRequests(requests -> requests
                            .requestMatchers("/auth/csrf", "/error").permitAll()
                            .anyRequest().authenticated())
                    // Browsers get the log in page, API clients a plain 401.
                    .formLogin(Customizer.withDefaults())
                    .exceptionHandling(errors -> errors.defaultAuthenticationEntryPointFor(
                            new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED), request -> {
                                String accept = request.getHeader("Accept");
                                return accept == null || !accept.contains("text/html");
                            }))
                    .sessionManagement(session -> session.sessionFixation(fixation -> fixation.changeSessionId()))
                    .headers(headers -> headers
                            .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'self'; "
                                    + "img-src 'self' data:; style-src 'self' 'unsafe-inline'; object-src 'none'; "
                                    + "frame-ancestors 'none'; base-uri 'self'; form-action 'self'"))
                            .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER)));
            return http.build();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "app.security.enabled", havingValue = "false")
    static class Disabled {

        @Bean
        SecurityFilterChain openSecurity(HttpSecurity http) throws Exception {
            http.authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                    .csrf(csrf -> csrf.disable());
            return http.build();
        }
    }
}
