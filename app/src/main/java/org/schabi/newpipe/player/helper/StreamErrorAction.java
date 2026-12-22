package org.schabi.newpipe.player.helper;

/**
 * What to do when the playback fails with an error which isn't a {@link
 * com.google.android.exoplayer2.PlaybackException#ERROR_CODE_BEHIND_LIVE_WINDOW BEHIND_LIVE_WINDOW}
 * error, see {@link StreamErrorClassifier}.
 */
public enum StreamErrorAction {
    /**
     * The stream URLs may have expired: load the stream info of the current item again and resume
     * the playback where it stopped.
     */
    RECOVER_WITH_FRESH_STREAM_INFO,

    /**
     * The stream cannot be played, so skip it: report the error on the play queue.
     */
    SKIP_STREAM,

    /**
     * The error is likely caused by the network: keep the item and reload the play queue with the
     * cached stream info, retrying until the network works again.
     */
    RELOAD_FROM_CACHE,

    /**
     * The playback is too far behind the live edge, so restart it at the default position.
     */
    RESTART_AT_LIVE_EDGE,

    /**
     * The error is not recoverable, so stop the playback.
     */
    SHUTDOWN
}
