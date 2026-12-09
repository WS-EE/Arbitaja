package com.arbitaja.backend.common.security;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Slows down password guessing on {@code POST /login-user} (spec 0018, decisions/0019.*). Failures
 * are counted three ways, each with its own limit in {@link #WINDOW}:
 * <ul>
 *   <li>per account and client address (5): someone guessing from elsewhere can't lock a judge out;</li>
 *   <li>per address across all accounts (20): one address trying many accounts;</li>
 *   <li>per account from any address (30): a backstop where addresses can't be trusted (a client
 *       on the server's private network can set its own X-Forwarded-For), at the price that
 *       30 failures lock the account for everyone.</li>
 * </ul>
 * Over a limit, logins are refused for {@link #LOCK} (429). A successful login clears the count for
 * its account and address.
 *
 * <p>Kept in memory: one backend instance runs today, and a restart forgets the counts.
 */
@Component
public class LoginThrottle {

    static final int MAX_FAILURES_PER_ACCOUNT = 5;
    static final int MAX_FAILURES_PER_ADDRESS = 20;
    static final int MAX_FAILURES_PER_USERNAME = 30;
    static final Duration WINDOW = Duration.ofMinutes(15);
    static final Duration LOCK = Duration.ofMinutes(15);
    private static final int PRUNE_ABOVE = 10_000;

    private final Clock clock;
    private final Map<String, Counter> counters = new ConcurrentHashMap<>();

    public LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /** How much longer logins for this account from this address are refused, if they are. */
    public Optional<Duration> blockedFor(String username, String address) {
        Instant now = clock.instant();
        Duration longest = Stream.of(accountKey(username, address), addressKey(address), usernameKey(username))
            .map(key -> remaining(key, now))
            .max(Duration::compareTo)
            .orElse(Duration.ZERO);
        return longest.isZero() ? Optional.empty() : Optional.of(longest);
    }

    public void recordFailure(String username, String address) {
        Instant now = clock.instant();
        count(accountKey(username, address), MAX_FAILURES_PER_ACCOUNT, now);
        count(addressKey(address), MAX_FAILURES_PER_ADDRESS, now);
        count(usernameKey(username), MAX_FAILURES_PER_USERNAME, now);
        if (counters.size() > PRUNE_ABOVE) {
            counters.entrySet().removeIf(entry -> entry.getValue().idle(now));
        }
    }

    public void recordSuccess(String username, String address) {
        counters.remove(accountKey(username, address));
    }

    private Duration remaining(String key, Instant now) {
        Counter counter = counters.get(key);
        return counter == null ? Duration.ZERO : counter.lockedFor(now);
    }

    private void count(String key, int limit, Instant now) {
        counters.computeIfAbsent(key, k -> new Counter()).failure(now, limit);
    }

    private static String accountKey(String username, String address) {
        return "account:" + normalized(username) + "|" + address;
    }

    private static String usernameKey(String username) {
        return "username:" + normalized(username);
    }

    private static String normalized(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private static String addressKey(String address) {
        return "address:" + address;
    }

    private static final class Counter {
        private final Deque<Instant> failures = new ArrayDeque<>();
        private Instant lockedUntil = Instant.MIN;

        synchronized void failure(Instant now, int limit) {
            failures.addLast(now);
            while (!failures.isEmpty() && failures.peekFirst().isBefore(now.minus(WINDOW))) {
                failures.removeFirst();
            }
            if (failures.size() >= limit) {
                lockedUntil = now.plus(LOCK);
                failures.clear();
            }
        }

        synchronized Duration lockedFor(Instant now) {
            return now.isBefore(lockedUntil) ? Duration.between(now, lockedUntil) : Duration.ZERO;
        }

        synchronized boolean idle(Instant now) {
            return !now.isBefore(lockedUntil)
                && (failures.isEmpty() || failures.peekLast().isBefore(now.minus(WINDOW)));
        }
    }
}
