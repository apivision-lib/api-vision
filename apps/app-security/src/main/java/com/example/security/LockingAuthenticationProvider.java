package com.example.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

/** Refuses a user name from one address for a while after too many wrong passwords. */
class LockingAuthenticationProvider extends DaoAuthenticationProvider {

    private static final int MAX_TRACKED = 10_000;

    private record Failures(int count, Instant last) {
    }

    private final Map<String, Failures> failures = new ConcurrentHashMap<>();
    private final int maxAttempts;
    private final Duration lockDuration;

    LockingAuthenticationProvider(UserDetailsService users, PasswordEncoder encoder, int maxAttempts,
            Duration lockDuration) {
        super(users);
        setPasswordEncoder(encoder);
        this.maxAttempts = maxAttempts;
        this.lockDuration = lockDuration;
    }

    @Override
    public Authentication authenticate(Authentication attempt) {
        String key = attempt.getName() + "|" + (attempt.getDetails() instanceof WebAuthenticationDetails web
                ? web.getRemoteAddress() : "");
        Instant now = Instant.now();
        Failures earlier = failures.get(key);
        if (earlier != null && earlier.last().plus(lockDuration).isBefore(now)) {
            failures.remove(key);
            earlier = null;
        }
        if (earlier != null && earlier.count() >= maxAttempts) {
            throw new LockedException("Too many wrong passwords. Try again later.");
        }
        try {
            Authentication result = super.authenticate(attempt);
            failures.remove(key);
            return result;
        } catch (BadCredentialsException error) {
            if (failures.size() >= MAX_TRACKED) {
                failures.values().removeIf(entry -> entry.last().plus(lockDuration).isBefore(now));
            }
            failures.merge(key, new Failures(1, now), (old, one) -> new Failures(old.count() + 1, now));
            throw error;
        }
    }
}
