package org.schabi.newpipe.player.helper;

/**
 * Decides whether a stream which failed during playback should be recovered by fetching its
 * stream info again (and therefore fresh stream URLs), and how long to wait before doing so.
 *
 * <p>
 * Stream URLs can stop working while a stream is playing: services like YouTube invalidate them
 * or start answering requests with HTTP error codes (e.g. {@code 403}) after some time. In that
 * case, the only way to continue the playback is to resolve the stream again, which is what
 * restarting the app does.
 * </p>
 *
 * <p>
 * The number of recovery attempts in a row is limited, so that streams which are broken beyond
 * URL expiration (e.g. videos which were removed or which are geo-restricted) don't cause an
 * endless loop of reloads. As soon as playback has been working for
 * {@link #STABLE_PLAYBACK_RESET_MILLIS}, the counter is reset: a stream which fails again much
 * later deserves new recovery attempts.
 * </p>
 *
 * <p>
 * This class is not thread-safe and is meant to be used from a single thread.
 * </p>
 */
public final class StreamErrorRecoveryPolicy {
    /**
     * The value returned by {@link #getRetryDelayMillis(long)} when no recovery attempt should be
     * made.
     */
    public static final long NO_RETRY = -1;

    /**
     * The maximum number of recovery attempts done in a row, before giving up.
     */
    public static final int MAX_CONSECUTIVE_ATTEMPTS = 3;

    /**
     * The time of successful playback after which the counter of consecutive recovery attempts is
     * reset.
     */
    public static final long STABLE_PLAYBACK_RESET_MILLIS = 60_000;

    /**
     * The delay before the first recovery attempt. It is multiplied by the number of the attempt,
     * so that the service isn't hammered with requests if errors happen immediately.
     */
    public static final long BASE_RETRY_DELAY_MILLIS = 1_000;

    private static final long NO_ATTEMPT_YET = Long.MIN_VALUE;

    /**
     * The number of consecutive attempts, used for the delay and for giving up. It is reset when
     * the playback worked for {@link #STABLE_PLAYBACK_RESET_MILLIS}, so that a stream which only
     * fails rarely gets new attempts.
     */
    private int consecutiveAttempts;

    /**
     * The number of recovery attempts done for the current stream, which is only reset when
     * another stream is played. It is needed to decide when to recreate the poTokens: a stream
     * can fail every few minutes, which resets {@link #consecutiveAttempts} but is still the same
     * stream failing again.
     */
    private int recoveryAttemptsForCurrentItem;

    private long lastAttemptTimeMillis = NO_ATTEMPT_YET;

    /**
     * Reports a playback error caused by a stream source and returns how long to wait before
     * recovering from it.
     *
     * @param nowMillis the current time, in milliseconds, from a monotonic clock, such as
     *                  {@link android.os.SystemClock#elapsedRealtime()}
     * @return the delay, in milliseconds, before reloading the stream, or {@link #NO_RETRY} if
     * the stream should not be recovered
     */
    public long getRetryDelayMillis(final long nowMillis) {
        return getRetryDelayMillis(nowMillis, MAX_CONSECUTIVE_ATTEMPTS);
    }

    /**
     * Same as {@link #getRetryDelayMillis(long)}, with a custom maximum number of consecutive
     * attempts, e.g. for errors which can only be caused by a stale stream URL in rare cases.
     *
     * @param nowMillis   the current time, in milliseconds, from a monotonic clock
     * @param maxAttempts the maximum number of consecutive attempts
     * @return the delay, in milliseconds, before reloading the stream, or {@link #NO_RETRY} if
     * the stream should not be recovered
     */
    public long getRetryDelayMillis(final long nowMillis, final int maxAttempts) {
        if (lastAttemptTimeMillis != NO_ATTEMPT_YET
                && nowMillis - lastAttemptTimeMillis >= STABLE_PLAYBACK_RESET_MILLIS) {
            consecutiveAttempts = 0;
        }

        if (consecutiveAttempts >= maxAttempts) {
            return NO_RETRY;
        }

        ++consecutiveAttempts;
        ++recoveryAttemptsForCurrentItem;
        lastAttemptTimeMillis = nowMillis;
        return BASE_RETRY_DELAY_MILLIS * consecutiveAttempts;
    }

    /**
     * Resets this policy, e.g. because the user started another stream, which is unrelated to
     * the previous one.
     */
    public void reset() {
        consecutiveAttempts = 0;
        recoveryAttemptsForCurrentItem = 0;
        lastAttemptTimeMillis = NO_ATTEMPT_YET;
    }

    /**
     * @return how many recovery attempts have been made in a row
     */
    public int getConsecutiveAttempts() {
        return consecutiveAttempts;
    }

    /**
     * @return how many recovery attempts have been made for the stream which is currently
     * played, regardless of how much time passed between them
     */
    public int getRecoveryAttemptsForCurrentItem() {
        return recoveryAttemptsForCurrentItem;
    }
}
