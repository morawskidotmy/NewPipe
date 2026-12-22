package org.schabi.newpipe.util.potoken

/**
 * Limits how often the poToken generator is recreated, since doing so is expensive: it requires a
 * new visitor data request and a new WebView running BotGuard.
 *
 * <p>This class is not thread-safe and is meant to be used from a single thread.</p>
 */
class PoTokenResetRateLimiter(private val minimumIntervalMillis: Long) {
    init {
        require(minimumIntervalMillis > 0) { "the interval must be positive" }
    }

    private var lastAcceptedMillis = Long.MIN_VALUE

    /**
     * Checks whether a reset is allowed now, and remembers it if it is.
     *
     * @param nowMillis the current time, in milliseconds, from a monotonic clock
     * @return whether a reset is allowed, i.e. whether none was accepted within the last
     * [minimumIntervalMillis]
     */
    fun tryReset(nowMillis: Long): Boolean {
        if (lastAcceptedMillis != Long.MIN_VALUE &&
            nowMillis - lastAcceptedMillis < minimumIntervalMillis
        ) {
            return false
        }

        lastAcceptedMillis = nowMillis
        return true
    }
}
