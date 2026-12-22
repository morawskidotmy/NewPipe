package org.schabi.newpipe.player.helper;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.schabi.newpipe.player.helper.StreamErrorRecoveryPolicy.BASE_RETRY_DELAY_MILLIS;
import static org.schabi.newpipe.player.helper.StreamErrorRecoveryPolicy.MAX_CONSECUTIVE_ATTEMPTS;
import static org.schabi.newpipe.player.helper.StreamErrorRecoveryPolicy.MAX_PO_TOKEN_RESETS_FOR_CURRENT_ITEM;
import static org.schabi.newpipe.player.helper.StreamErrorRecoveryPolicy.NO_RETRY;

public class StreamErrorRecoveryPolicyTest {

    @Test
    public void firstAttemptsAreDelayedMoreAndMore() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis());
        assertEquals(2 * BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis());
        assertEquals(3 * BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis());
    }

    @Test
    public void noMoreAttemptsAreMadeAfterTheMaximum() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        for (int i = 0; i < MAX_CONSECUTIVE_ATTEMPTS; ++i) {
            assertEquals((i + 1) * BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis());
        }

        assertEquals(NO_RETRY, policy.getRetryDelayMillis());
        assertEquals(NO_RETRY, policy.getRetryDelayMillis());
    }

    @Test
    public void stablePlaybackAllowsNewAttempts() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        for (int i = 0; i < MAX_CONSECUTIVE_ATTEMPTS; ++i) {
            policy.getRetryDelayMillis();
        }
        assertEquals(NO_RETRY, policy.getRetryDelayMillis());

        // the stream kept playing for long enough, so it deserves new attempts
        policy.onStablePlayback();
        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis());
    }

    @Test
    public void stablePlaybackKeepsTheAttemptsMadeForTheStream() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        policy.getRetryDelayMillis();
        policy.onStablePlayback();
        policy.getRetryDelayMillis();

        assertEquals(1, policy.getConsecutiveAttempts());
        assertEquals(2, policy.getRecoveryAttemptsForCurrentItem());
    }

    @Test
    public void customMaxAttemptsAreRespected() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(1));
        assertEquals(NO_RETRY, policy.getRetryDelayMillis(1));
    }

    @Test
    public void maxAttemptsAreCheckedAgainstTheConsecutiveAttempts() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        policy.getRetryDelayMillis();
        policy.getRetryDelayMillis();

        // the attempt budget of an error which only allows a single attempt is already used up
        assertEquals(NO_RETRY, policy.getRetryDelayMillis(1));
        // ... but the shared budget of the other errors still has an attempt left
        assertEquals(3 * BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis());
    }

    @Test
    public void poTokensAreRecreatedAfterTheFirstAttemptOnly() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        assertFalse(policy.shouldRecreatePoTokens());
        policy.getRetryDelayMillis();
        assertFalse(policy.shouldRecreatePoTokens());

        policy.getRetryDelayMillis();
        assertTrue(policy.shouldRecreatePoTokens());
    }

    @Test
    public void poTokensAreNotRecreatedTooOftenForTheSameStream() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        policy.getRetryDelayMillis();
        policy.getRetryDelayMillis();

        for (int i = 0; i < MAX_PO_TOKEN_RESETS_FOR_CURRENT_ITEM; ++i) {
            assertTrue(policy.shouldRecreatePoTokens());
            policy.onPoTokensRecreated();
        }

        assertFalse(policy.shouldRecreatePoTokens());
    }

    @Test
    public void resetAllowsNewAttemptsAndPoTokenResets() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        for (int i = 0; i < MAX_CONSECUTIVE_ATTEMPTS; ++i) {
            policy.getRetryDelayMillis();
        }
        policy.onPoTokensRecreated();
        policy.onPoTokensRecreated();
        assertEquals(MAX_CONSECUTIVE_ATTEMPTS, policy.getRecoveryAttemptsForCurrentItem());

        policy.reset();

        assertEquals(0, policy.getRecoveryAttemptsForCurrentItem());
        assertEquals(0, policy.getConsecutiveAttempts());
        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis());
        assertFalse(policy.shouldRecreatePoTokens());
    }
}
