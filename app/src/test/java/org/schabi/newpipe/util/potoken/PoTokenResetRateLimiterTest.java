package org.schabi.newpipe.util.potoken;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PoTokenResetRateLimiterTest {
    private static final long INTERVAL_MILLIS = 30_000;

    @Test
    public void firstResetIsAlwaysAccepted() {
        final PoTokenResetRateLimiter rateLimiter = new PoTokenResetRateLimiter(INTERVAL_MILLIS);

        // the time of the first reset doesn't matter, e.g. it can be right after a reboot
        assertTrue(rateLimiter.tryReset(0));
        assertTrue(new PoTokenResetRateLimiter(INTERVAL_MILLIS).tryReset(1_000_000));
    }

    @Test
    public void resetsAreRejectedWithinTheInterval() {
        final PoTokenResetRateLimiter rateLimiter = new PoTokenResetRateLimiter(INTERVAL_MILLIS);

        assertTrue(rateLimiter.tryReset(10_000));
        assertFalse(rateLimiter.tryReset(10_001));
        assertFalse(rateLimiter.tryReset(10_000 + INTERVAL_MILLIS - 1));
    }

    @Test
    public void resetsAreAcceptedAgainAfterTheInterval() {
        final PoTokenResetRateLimiter rateLimiter = new PoTokenResetRateLimiter(INTERVAL_MILLIS);

        assertTrue(rateLimiter.tryReset(10_000));
        assertTrue(rateLimiter.tryReset(10_000 + INTERVAL_MILLIS));
        // the interval is measured from the last accepted reset
        assertFalse(rateLimiter.tryReset(10_000 + INTERVAL_MILLIS + 1));
    }
}
