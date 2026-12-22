package org.schabi.newpipe.util.potoken

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import org.schabi.newpipe.App
import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.InnertubeClientRequestInfo
import org.schabi.newpipe.extractor.services.youtube.PoTokenProvider
import org.schabi.newpipe.extractor.services.youtube.PoTokenResult
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.util.DeviceUtils

object PoTokenProviderImpl : PoTokenProvider {
    val TAG = PoTokenProviderImpl::class.simpleName
    private val webViewSupported by lazy { DeviceUtils.supportsWebView() }
    private var webViewBadImpl = false // whether the system has a bad WebView implementation

    private object WebPoTokenGenLock
    private var webPoTokenVisitorData: String? = null
    private var webPoTokenStreamingPot: String? = null
    private var webPoTokenGenerator: PoTokenGenerator? = null

    /**
     * Whether the WebView-based poToken generator and the visitor data it is tied to must be
     * recreated the next time a poToken is requested.
     *
     * <p>This is set without acquiring [WebPoTokenGenLock] on purpose: that lock is held by
     * background threads during network requests and during the (blocking) WebView initialization,
     * which itself requires the main thread to make progress, so waiting for it on the main thread
     * could stall the app or even deadlock it.</p>
     */
    private val webPoTokenGeneratorResetRequested = AtomicBoolean(false)

    /**
     * The minimum time between two poToken resets, since recreating the generator is expensive and
     * a poToken which has just been rejected is unlikely to work again that quickly.
     */
    private const val MIN_PO_TOKEN_RESET_INTERVAL_MILLIS = 2 * 60 * 1000L

    /**
     * How long a poToken generator which is being replaced is kept alive, so that the poTokens
     * which are being generated with it can still be obtained.
     */
    private const val GENERATOR_CLOSE_DELAY_MILLIS = 30 * 1000L

    private val poTokenResetRateLimiter =
        PoTokenResetRateLimiter(MIN_PO_TOKEN_RESET_INTERVAL_MILLIS)

    override fun getWebClientPoToken(videoId: String): PoTokenResult? {
        if (!webViewSupported || webViewBadImpl) {
            return null
        }

        try {
            return getWebClientPoToken(videoId = videoId, forceRecreate = false)
        } catch (e: RuntimeException) {
            // RxJava's Single wraps exceptions into RuntimeErrors, so we need to unwrap them here
            when (val cause = e.cause) {
                is BadWebViewException -> {
                    Log.e(TAG, "Could not obtain poToken because WebView is broken", e)
                    webViewBadImpl = true
                    return null
                }

                null -> throw e

                else -> throw cause // includes PoTokenException
            }
        }
    }

    /**
     * Requests the recreation of the WebView-based poToken generator and of the visitor data it is
     * tied to, which happens the next time a poToken is requested. This is what an app restart
     * does, and is needed when YouTube starts rejecting the poTokens previously generated for
     * streams (which results in stream URLs returning HTTP 403 errors).
     *
     * <p>This method doesn't block and doesn't wait for a poToken generation which is in progress,
     * so it is safe to call it from the main thread.</p>
     *
     * @return whether the reset has been accepted; requests done shortly after a previous one are
     * ignored, since recreating the poToken generator is expensive
     */
    fun requestWebClientPoTokenReset(): Boolean {
        if (!poTokenResetRateLimiter.tryReset(SystemClock.elapsedRealtime())) {
            Log.w(TAG, "Not resetting the poToken generator again so soon")
            return false
        }

        webPoTokenGeneratorResetRequested.set(true)
        Log.w(TAG, "The poToken generator will be recreated for the next poToken request")
        return true
    }

    /**
     * @param forceRecreate whether to force the recreation of [webPoTokenGenerator], to be used in
     * case the current [webPoTokenGenerator] threw an error last time
     * [PoTokenGenerator.generatePoToken] was called
     */
    private fun getWebClientPoToken(videoId: String, forceRecreate: Boolean): PoTokenResult {
        // just a helper class since Kotlin does not have builtin support for 4-tuples
        data class Quadruple<T1, T2, T3, T4>(val t1: T1, val t2: T2, val t3: T3, val t4: T4)

        val (poTokenGenerator, visitorData, streamingPot, hasBeenRecreated) =
            synchronized(WebPoTokenGenLock) {
                // A reset might have been requested without this lock being acquired, see
                // requestWebClientPoTokenReset()
                val resetRequested = webPoTokenGeneratorResetRequested.getAndSet(false)

                val shouldRecreate = webPoTokenGenerator == null || forceRecreate ||
                    resetRequested || webPoTokenGenerator!!.isExpired()

                if (shouldRecreate) {
                    Log.w(TAG, "Recreating the poToken generator")

                    try {
                        val innertubeClientRequestInfo = InnertubeClientRequestInfo.ofWebClient()
                        innertubeClientRequestInfo.clientInfo.clientVersion =
                            YoutubeParsingHelper.getClientVersion()

                        webPoTokenVisitorData = YoutubeParsingHelper.getVisitorDataFromInnertube(
                            innertubeClientRequestInfo,
                            NewPipe.getPreferredLocalization(),
                            NewPipe.getPreferredContentCountry(),
                            YoutubeParsingHelper.getYouTubeHeaders(),
                            YoutubeParsingHelper.YOUTUBEI_V1_URL,
                            null,
                            false
                        )
                        // Close the current webPoTokenGenerator on the main thread, but only
                        // after a delay: poTokens may still be generated with it by another
                        // thread, and closing it fails those generations.
                        val previousGenerator = webPoTokenGenerator
                        webPoTokenGenerator = null
                        previousGenerator?.let {
                            Handler(Looper.getMainLooper()).postDelayed(
                                { it.close() },
                                GENERATOR_CLOSE_DELAY_MILLIS
                            )
                        }

                        // create a new webPoTokenGenerator
                        webPoTokenGenerator = PoTokenWebView
                            .newPoTokenGenerator(App.instance).blockingGet()

                        // The streaming poToken needs to be generated exactly once before
                        // generating any other (player) tokens.
                        webPoTokenStreamingPot = webPoTokenGenerator!!
                            .generatePoToken(webPoTokenVisitorData!!).blockingGet()
                    } catch (throwable: Throwable) {
                        // Don't lose the request to recreate the generator, so that it is done
                        // again the next time a poToken is needed.
                        webPoTokenGeneratorResetRequested.set(true)
                        throw throwable
                    }
                }

                return@synchronized Quadruple(
                    webPoTokenGenerator!!,
                    webPoTokenVisitorData!!,
                    webPoTokenStreamingPot!!,
                    shouldRecreate
                )
            }

        val playerPot = try {
            // Not using synchronized here, since poTokenGenerator would be able to generate
            // multiple poTokens in parallel if needed. The only important thing is for exactly one
            // visitorData/streaming poToken to be generated before anything else.
            poTokenGenerator.generatePoToken(videoId).blockingGet()
        } catch (throwable: Throwable) {
            if (hasBeenRecreated) {
                // the poTokenGenerator has just been recreated (and possibly this is already the
                // second time we try), so there is likely nothing we can do
                throw throwable
            } else {
                // retry, this time recreating the [webPoTokenGenerator] from scratch;
                // this might happen for example if NewPipe goes in the background and the WebView
                // content is lost
                Log.e(TAG, "Failed to obtain poToken, retrying", throwable)
                return getWebClientPoToken(videoId = videoId, forceRecreate = true)
            }
        }

        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "poToken for $videoId: playerPot=$playerPot, " +
                    "streamingPot=$streamingPot, visitor_data=$visitorData"
            )
        }

        return PoTokenResult(visitorData, playerPot, streamingPot)
    }
}
