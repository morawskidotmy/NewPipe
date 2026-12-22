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
 * The number of attempts in a row is limited, so that streams which are broken beyond URL
 * expiration (e.g. videos which were removed or which are geo-restricted) don't cause an endless
 * loop of reloads. As soon as the playback worked for a while, see
 * {@link #onStablePlayback()}, the counter is reset: a stream which fails again much later
 * deserves new attempts.
 * </p>
 *
 * <p>
 * This class is not thread-safe and is meant to be used from a single thread.
 * </p>
 */
public final class StreamErrorRecoveryPolicy {
    /**
     * The value returned by the {@code onStreamError} methods when no recovery attempt should
     * be made.
     */
    public static final long NO_RETRY = -1;

    /**
     * The maximum number of recovery attempts done in a row, before giving up.
     */
    public static final int MAX_CONSECUTIVE_ATTEMPTS = 3;

    /**
     * The maximum number of times the poTokens of the stream which is played are recreated, since
     * a poToken generation is expensive. One recreation is enough: the recovery attempts of a
     * stream are done within a few seconds, while the poToken generator cannot be recreated again
     * that quickly.
     */
    public static final int MAX_PO_TOKEN_RESETS_FOR_CURRENT_ITEM = 1;

    /**
     * The delay before the first recovery attempt. It is multiplied by the number of the attempt,
     * so that the service isn't hammered with requests if errors happen immediately.
     */
    public static final long BASE_RETRY_DELAY_MILLIS = 1_000;

    private int consecutiveAttempts;
    private int recoveryAttemptsForCurrentItem;
    private int poTokenResetsForCurrentItem;

    /**
     * Reports a playback error caused by a stream source and returns how long to wait before
     * recovering from it.
     *
     * @return the delay, in milliseconds, before reloading the stream, or {@link #NO_RETRY} if
     * the stream should not be recovered
     */
    public long onStreamError() {
        return onStreamError(MAX_CONSECUTIVE_ATTEMPTS);
    }

    /**
     * Same as {@link #onStreamError()}, with a custom maximum number of consecutive attempts, e.g.
     * for errors which can only be caused by a stale stream URL in rare cases.
     *
     * @param maxAttempts the maximum number of consecutive attempts
     * @return the delay, in milliseconds, before reloading the stream, or {@link #NO_RETRY} if
     * the stream should not be recovered
     */
    public long onStreamError(final int maxAttempts) {
        if (consecutiveAttempts >= maxAttempts) {
            return NO_RETRY;
        }

        ++consecutiveAttempts;
        ++recoveryAttemptsForCurrentItem;
        return BASE_RETRY_DELAY_MILLIS * consecutiveAttempts;
    }

    /**
     * To be called when the playback of the current stream worked for a while, so that the next
     * failure of this stream gets its own attempts. The number of attempts made for the stream is
     * kept, as it is still the same stream failing.
     */
    public void onStablePlayback() {
        consecutiveAttempts = 0;
    }

    /**
     * Resets this policy, e.g. because another stream is played, which is unrelated to the
     * previous one.
     */
    public void reset() {
        consecutiveAttempts = 0;
        recoveryAttemptsForCurrentItem = 0;
        poTokenResetsForCurrentItem = 0;
    }

    /**
     * @return whether the poTokens of the current stream should be recreated for the next recovery
     * attempt, which is the case when the fresh stream URLs alone didn't help
     */
    public boolean shouldRecreatePoTokens() {
        return recoveryAttemptsForCurrentItem >= 2
                && poTokenResetsForCurrentItem < MAX_PO_TOKEN_RESETS_FOR_CURRENT_ITEM;
    }

    /**
     * To be called when the poTokens have been recreated, so that they are not recreated again
     * and again for the same stream. Once the poTokens have been recreated
     * {@link #MAX_PO_TOKEN_RESETS_FOR_CURRENT_ITEM} times, the stream is given up on after a few
     * attempts instead of recreating the poTokens forever.
     */
    public void onPoTokensRecreated() {
        ++poTokenResetsForCurrentItem;
    }

    /**
     * @return how many recovery attempts have been made in a row
     */
    public int getConsecutiveAttempts() {
        return consecutiveAttempts;
    }

    /**
     * @return how many recovery attempts have been made for the stream which is currently played,
     * regardless of how much time passed between them
     */
    public int getRecoveryAttemptsForCurrentItem() {
        return recoveryAttemptsForCurrentItem;
    }
}
