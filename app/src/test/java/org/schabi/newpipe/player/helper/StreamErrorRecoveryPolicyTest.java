package org.schabi.newpipe.player.helper;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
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

        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.onStreamError());
        assertEquals(2 * BASE_RETRY_DELAY_MILLIS, policy.onStreamError());
        assertEquals(3 * BASE_RETRY_DELAY_MILLIS, policy.onStreamError());
    }

    @Test
    public void noMoreAttemptsAreMadeAfterTheMaximum() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        for (int i = 0; i < MAX_CONSECUTIVE_ATTEMPTS; ++i) {
            assertEquals((i + 1) * BASE_RETRY_DELAY_MILLIS, policy.onStreamError());
        }

        assertEquals(NO_RETRY, policy.onStreamError());
        assertEquals(NO_RETRY, policy.onStreamError());
    }

    @Test
    public void stablePlaybackAllowsNewAttempts() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        for (int i = 0; i < MAX_CONSECUTIVE_ATTEMPTS; ++i) {
            policy.onStreamError();
        }
        assertEquals(NO_RETRY, policy.onStreamError());

        // the stream kept playing for long enough, so it deserves new attempts
        policy.onStablePlayback();
        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.onStreamError());
    }

    @Test
    public void aStreamFailingAgainAfterStablePlaybackStillEscalates() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        policy.onStreamError();
        assertFalse(policy.shouldRecreatePoTokens());

        // the playback worked for a while, then the same stream failed again
        policy.onStablePlayback();
        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.onStreamError());

        assertTrue(policy.shouldRecreatePoTokens());
    }

    @Test
    public void customMaxAttemptsAreRespected() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.onStreamError(1));
        assertEquals(NO_RETRY, policy.onStreamError(1));
    }

    @Test
    public void maxAttemptsAreCheckedAgainstTheConsecutiveAttempts() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        policy.onStreamError();
        policy.onStreamError();

        // the attempt budget of an error which only allows a single attempt is already used up
        assertEquals(NO_RETRY, policy.onStreamError(1));
        // ... but the shared budget of the other errors still has an attempt left
        assertEquals(3 * BASE_RETRY_DELAY_MILLIS, policy.onStreamError());
    }

    @Test
    public void poTokensAreRecreatedAfterTheFirstAttemptOnly() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        assertFalse(policy.shouldRecreatePoTokens());
        policy.onStreamError();
        assertFalse(policy.shouldRecreatePoTokens());

        policy.onStreamError();
        assertTrue(policy.shouldRecreatePoTokens());
    }

    @Test
    public void poTokensAreNotRecreatedTooOftenForTheSameStream() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        policy.onStreamError();
        policy.onStreamError();

        for (int i = 0; i < MAX_PO_TOKEN_RESETS_FOR_CURRENT_ITEM; ++i) {
            assertTrue(policy.shouldRecreatePoTokens());
            policy.onPoTokensRecreated();
        }

        assertFalse(policy.shouldRecreatePoTokens());
    }

    @Test
    public void aStreamFailingAgainAndAgainAfterStablePlaybackIsAlwaysRecovered() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();
        int poTokenResets = 0;

        // the reported problem: the stream plays for a while, then fails, again and again
        for (int failure = 0; failure < 10; ++failure) {
            assertNotEquals(NO_RETRY, policy.onStreamError());

            if (policy.shouldRecreatePoTokens()) {
                policy.onPoTokensRecreated();
                ++poTokenResets;
            }

            policy.onStablePlayback();
        }

        // the poTokens are recreated a limited number of times only
        assertEquals(MAX_PO_TOKEN_RESETS_FOR_CURRENT_ITEM, poTokenResets);
    }

    @Test
    public void resetAllowsNewAttemptsAndPoTokenResets() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        for (int i = 0; i < MAX_CONSECUTIVE_ATTEMPTS; ++i) {
            policy.onStreamError();
        }
        policy.onPoTokensRecreated();
        policy.onPoTokensRecreated();
        assertEquals(MAX_CONSECUTIVE_ATTEMPTS, policy.getRecoveryAttemptsForCurrentItem());

        policy.reset();

        assertEquals(0, policy.getRecoveryAttemptsForCurrentItem());
        assertEquals(0, policy.getConsecutiveAttempts());
        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.onStreamError());
        assertFalse(policy.shouldRecreatePoTokens());
    }
}
