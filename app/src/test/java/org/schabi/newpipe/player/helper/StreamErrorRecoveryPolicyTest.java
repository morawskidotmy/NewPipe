package org.schabi.newpipe.player.helper;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.schabi.newpipe.player.helper.StreamErrorRecoveryPolicy.BASE_RETRY_DELAY_MILLIS;
import static org.schabi.newpipe.player.helper.StreamErrorRecoveryPolicy.MAX_CONSECUTIVE_ATTEMPTS;
import static org.schabi.newpipe.player.helper.StreamErrorRecoveryPolicy.NO_RETRY;
import static org.schabi.newpipe.player.helper.StreamErrorRecoveryPolicy.STABLE_PLAYBACK_RESET_MILLIS;

public class StreamErrorRecoveryPolicyTest {

    @Test
    public void firstAttemptsAreDelayedMoreAndMore() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(0));
        assertEquals(2 * BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(1));
        assertEquals(3 * BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(2));
    }

    @Test
    public void noMoreAttemptsAreMadeAfterTheMaximum() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        for (int i = 0; i < MAX_CONSECUTIVE_ATTEMPTS; ++i) {
            assertEquals((i + 1) * BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(i));
        }

        assertEquals(NO_RETRY, policy.getRetryDelayMillis(MAX_CONSECUTIVE_ATTEMPTS));
        assertEquals(NO_RETRY, policy.getRetryDelayMillis(MAX_CONSECUTIVE_ATTEMPTS + 1));
    }

    @Test
    public void attemptsAreAllowedAgainAfterStablePlayback() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        for (int i = 0; i < MAX_CONSECUTIVE_ATTEMPTS; ++i) {
            policy.getRetryDelayMillis(i);
        }
        assertEquals(NO_RETRY, policy.getRetryDelayMillis(MAX_CONSECUTIVE_ATTEMPTS));

        // the stream kept playing for long enough, so it deserves new attempts; the delay is
        // measured from the last attempt, which was made MAX_CONSECUTIVE_ATTEMPTS - 1 ms ago
        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(
                MAX_CONSECUTIVE_ATTEMPTS - 1 + STABLE_PLAYBACK_RESET_MILLIS));
    }

    @Test
    public void counterIsNotResetBeforeStablePlayback() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        policy.getRetryDelayMillis(0);
        assertEquals(2 * BASE_RETRY_DELAY_MILLIS,
                policy.getRetryDelayMillis(STABLE_PLAYBACK_RESET_MILLIS - 1));
    }

    @Test
    public void customMaxAttemptsAreRespected() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(0, 1));
        assertEquals(NO_RETRY, policy.getRetryDelayMillis(1, 1));
    }

    @Test
    public void maxAttemptsAreCheckedAgainstTheConsecutiveAttempts() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        policy.getRetryDelayMillis(0);
        policy.getRetryDelayMillis(1);

        // the attempt budget of an error which only allows a single attempt is already used up
        assertEquals(NO_RETRY, policy.getRetryDelayMillis(2, 1));
        // ... but the shared budget of the other errors still has an attempt left
        assertEquals(3 * BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(3));
    }

    @Test
    public void recoveryAttemptsForCurrentItemSurviveStablePlayback() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        // the stream failed, played for 90 seconds and failed again: the delays start over, but
        // it is still the same stream failing, so the poTokens are recreated for it
        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(0));
        assertEquals(1, policy.getRecoveryAttemptsForCurrentItem());

        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(90_000));
        assertEquals(2, policy.getRecoveryAttemptsForCurrentItem());
        // the delay counter has been reset by the playback which worked in between
        assertEquals(1, policy.getConsecutiveAttempts());
    }

    @Test
    public void recoveryAttemptsForCurrentItemAreResetForAnotherStream() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        policy.getRetryDelayMillis(0);
        policy.getRetryDelayMillis(90_000);
        assertEquals(2, policy.getRecoveryAttemptsForCurrentItem());

        policy.reset();

        assertEquals(0, policy.getRecoveryAttemptsForCurrentItem());
        assertEquals(0, policy.getConsecutiveAttempts());
    }

    @Test
    public void resetAllowsNewAttempts() {
        final StreamErrorRecoveryPolicy policy = new StreamErrorRecoveryPolicy();

        for (int i = 0; i < MAX_CONSECUTIVE_ATTEMPTS; ++i) {
            policy.getRetryDelayMillis(i);
        }
        assertEquals(MAX_CONSECUTIVE_ATTEMPTS, policy.getConsecutiveAttempts());

        policy.reset();

        assertEquals(0, policy.getConsecutiveAttempts());
        assertEquals(BASE_RETRY_DELAY_MILLIS, policy.getRetryDelayMillis(1));
    }
}
