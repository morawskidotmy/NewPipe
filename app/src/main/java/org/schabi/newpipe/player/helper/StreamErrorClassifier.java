package org.schabi.newpipe.player.helper;

import com.google.android.exoplayer2.PlaybackException;

/**
 * Decides what to do when the playback fails, based on the code of the error reported by
 * ExoPlayer.
 *
 * <p>
 * The distinction which matters the most is between errors which can be caused by stream URLs
 * which don't work anymore (e.g. because they expired or because the service started rejecting
 * them) and errors which can't be fixed by loading the stream info again, such as network errors.
 * The former are recovered by loading the stream info of the current item again, while the latter
 * keep the item and retry it, since skipping it would lose the playback position for a failure
 * which is not related to the stream.
 * </p>
 */
public final class StreamErrorClassifier {
    private StreamErrorClassifier() {
        // no instance
    }

    /**
     * @param errorCode the code of a {@link PlaybackException}
     * @return what to do to recover from the error
     */
    @SuppressWarnings("SwitchIntDef") // all the other error codes are not recoverable
    public static StreamErrorAction classify(final int errorCode) {
        switch (errorCode) {
            case PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW:
                return StreamErrorAction.RESTART_AT_LIVE_EDGE;

            case PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS:
            case PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE:
            case PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE:
                // The service answered with an error or with something which isn't media, which
                // is what happens when a stream URL expired or is rejected.
                return StreamErrorAction.RECOVER_WITH_FRESH_STREAM_INFO;

            case PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND:
            case PlaybackException.ERROR_CODE_IO_NO_PERMISSION:
            case PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED:
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED:
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED:
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED:
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED:
                // Loading the stream info again cannot fix these errors.
                return StreamErrorAction.SKIP_STREAM;

            case PlaybackException.ERROR_CODE_TIMEOUT:
            case PlaybackException.ERROR_CODE_IO_UNSPECIFIED:
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED:
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT:
            case PlaybackException.ERROR_CODE_UNSPECIFIED:
                // These errors are usually caused by the network, e.g. when the stream info of
                // an item cannot be loaded because there is no connection.
                return StreamErrorAction.RELOAD_FROM_CACHE;

            default:
                // API, remote and renderer errors, and DRM ones, which cannot be recovered from.
                return StreamErrorAction.SHUTDOWN;
        }
    }

    /**
     * @param errorCode the code of a {@link PlaybackException}
     * @return how many recovery attempts a stream which failed with this error deserves, before it
     * is given up on
     */
    public static int maxRecoveryAttempts(final int errorCode) {
        // A position which is out of range is unlikely to be fixed by loading the stream again,
        // so only make a single attempt for it.
        return errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
                ? 1 : StreamErrorRecoveryPolicy.MAX_CONSECUTIVE_ATTEMPTS;
    }
}
