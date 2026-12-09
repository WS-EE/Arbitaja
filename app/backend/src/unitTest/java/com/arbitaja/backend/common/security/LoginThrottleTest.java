package com.arbitaja.backend.common.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginThrottleTest {

    private Instant now = Instant.parse("2026-12-09T10:00:00Z");
    private final LoginThrottle throttle = new LoginThrottle(new Clock() {
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    });

    private void fail(String user, String address, int times) {
        for (int i = 0; i < times; i++) {
            throttle.recordFailure(user, address);
        }
    }

    @Test
    void fiveFailuresLockTheAccountFromThatAddressForFifteenMinutes() {
        fail("judge", "10.0.0.1", 4);
        assertEquals(Optional.empty(), throttle.blockedFor("judge", "10.0.0.1"));

        fail("judge", "10.0.0.1", 1);
        assertEquals(Optional.of(Duration.ofMinutes(15)), throttle.blockedFor("JUDGE ", "10.0.0.1"));

        now = now.plus(Duration.ofMinutes(15));
        assertEquals(Optional.empty(), throttle.blockedFor("judge", "10.0.0.1"));
    }

    @Test
    void someoneElseGuessingDoesNotLockTheJudgeOut() {
        fail("judge", "203.0.113.9", 5);

        assertTrue(throttle.blockedFor("judge", "203.0.113.9").isPresent());
        assertEquals(Optional.empty(), throttle.blockedFor("judge", "10.0.0.1"));
    }

    @Test
    void failuresOlderThanTheWindowDoNotCount() {
        fail("judge", "10.0.0.1", 4);
        now = now.plus(Duration.ofMinutes(16));
        fail("judge", "10.0.0.1", 1);

        assertEquals(Optional.empty(), throttle.blockedFor("judge", "10.0.0.1"));
    }

    @Test
    void aSuccessfulLoginClearsTheAccountCount() {
        fail("judge", "10.0.0.1", 4);
        throttle.recordSuccess("judge", "10.0.0.1");
        fail("judge", "10.0.0.1", 4);

        assertEquals(Optional.empty(), throttle.blockedFor("judge", "10.0.0.1"));
    }

    @Test
    void thirtyFailuresFromSpoofedAddressesLockTheAccountEverywhere() {
        for (int i = 0; i < 29; i++) {
            throttle.recordFailure("judge", "10.1.0." + i);
        }
        assertEquals(Optional.empty(), throttle.blockedFor("judge", "10.0.0.1"));

        throttle.recordFailure("judge", "10.1.0.99");

        assertTrue(throttle.blockedFor("judge", "10.0.0.1").isPresent());
        assertEquals(Optional.empty(), throttle.blockedFor("referee", "10.0.0.1"));
    }

    @Test
    void twentyFailuresFromOneAddressLockEveryAccountFromIt() {
        for (int i = 0; i < 20; i++) {
            throttle.recordFailure("user" + i, "198.51.100.7");
        }

        assertTrue(throttle.blockedFor("someone-new", "198.51.100.7").isPresent());
        assertEquals(Optional.empty(), throttle.blockedFor("someone-new", "10.0.0.1"));
    }
}
