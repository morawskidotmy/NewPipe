package org.schabi.newpipe.player.helper;

import com.google.android.exoplayer2.PlaybackException;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class StreamErrorClassifierTest {

    @Test
    public void liveEdgeErrorsRestartAtTheLiveEdge() {
        assertEquals(StreamErrorAction.RESTART_AT_LIVE_EDGE,
                StreamErrorClassifier.classify(
                        PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW));
    }

    @Test
    public void streamUrlErrorsAreRecoveredWithFreshStreamInfo() {
        assertEquals(StreamErrorAction.RECOVER_WITH_FRESH_STREAM_INFO,
                StreamErrorClassifier.classify(
                        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS));
        assertEquals(StreamErrorAction.RECOVER_WITH_FRESH_STREAM_INFO,
                StreamErrorClassifier.classify(
                        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE));
        assertEquals(StreamErrorAction.RECOVER_WITH_FRESH_STREAM_INFO,
                StreamErrorClassifier.classify(
                        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE));
    }

    @Test
    public void readPositionOutOfRangeGetsASingleAttempt() {
        assertEquals(1, StreamErrorClassifier.maxRecoveryAttempts(
                PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE));
        assertEquals(StreamErrorRecoveryPolicy.MAX_CONSECUTIVE_ATTEMPTS,
                StreamErrorClassifier.maxRecoveryAttempts(
                        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS));
    }

    @Test
    public void networkErrorsKeepTheItemAndTheCachedStreamInfo() {
        // skipping these would lose the playback position of a stream which is fine, e.g. when
        // the network is lost while watching a downloaded video
        assertEquals(StreamErrorAction.RELOAD_FROM_CACHE, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_TIMEOUT));
        assertEquals(StreamErrorAction.RELOAD_FROM_CACHE, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED));
        assertEquals(StreamErrorAction.RELOAD_FROM_CACHE, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED));
        assertEquals(StreamErrorAction.RELOAD_FROM_CACHE, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT));
        assertEquals(StreamErrorAction.RELOAD_FROM_CACHE, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_UNSPECIFIED));
    }

    @Test
    public void otherSourceErrorsSkipTheStream() {
        assertEquals(StreamErrorAction.SKIP_STREAM, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND));
        assertEquals(StreamErrorAction.SKIP_STREAM, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_IO_NO_PERMISSION));
        assertEquals(StreamErrorAction.SKIP_STREAM, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED));
        assertEquals(StreamErrorAction.SKIP_STREAM, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED));
        assertEquals(StreamErrorAction.SKIP_STREAM, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED));
        assertEquals(StreamErrorAction.SKIP_STREAM, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED));
        assertEquals(StreamErrorAction.SKIP_STREAM, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED));
    }

    @Test
    public void unrecoverableErrorsShutDown() {
        assertEquals(StreamErrorAction.SHUTDOWN, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED));
        assertEquals(StreamErrorAction.SHUTDOWN, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED));
        assertEquals(StreamErrorAction.SHUTDOWN, StreamErrorClassifier.classify(
                PlaybackException.ERROR_CODE_REMOTE_ERROR));
    }
}
