package org.schabi.newpipe.player.drm;

import org.junit.Before;
import org.junit.Test;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class SoundCloudDrmResolverTest {
    private static final String TRACK_URL = "https://soundcloud.com/artist/track";
    private static final String CLIENT_ID = "client-id";
    private static final String PLAYLIST_URL = "https://playback.example/playlist.m3u8?sig=1";
    private static final String LICENSE_TOKEN = "license-token";

    private final Map<String, String> responses = new HashMap<>();
    private final List<String> requests = new ArrayList<>();

    private final class FakeDownloader extends Downloader {
        @Override
        public Response execute(final Request request) throws IOException, ReCaptchaException {
            requests.add(request.url());
            final String body = responses.get(request.url());
            if (body == null) {
                return new Response(404, "Not found", Collections.emptyMap(), "",
                        request.url());
            }
            return new Response(200, "OK", Collections.emptyMap(), body, request.url());
        }
    }

    @Before
    public void setUp() {
        NewPipe.init(new FakeDownloader());
    }

    private static String transcoding(final String preset, final String protocol) {
        return "{\"url\":\"https://api-v2.soundcloud.com/media/track/" + preset + "/" + protocol
                + "\",\"preset\":\"" + preset + "\",\"format\":{\"protocol\":\"" + protocol
                + "\"}}";
    }

    private String resolveRequestUrl() {
        return "https://api-v2.soundcloud.com/resolve?url="
                + "https%3A%2F%2Fsoundcloud.com%2Fartist%2Ftrack&client_id=" + CLIENT_ID;
    }

    private String streamRequestUrl(final String preset) {
        return "https://api-v2.soundcloud.com/media/track/" + preset
                + "/ctr-encrypted-hls?client_id=" + CLIENT_ID + "&track_authorization=auth-token";
    }

    private void serveTrack(final String transcodings) {
        responses.put(resolveRequestUrl(), "{\"id\":123,\"title\":\"Sweat (I)\","
                + "\"duration\":209896,\"permalink_url\":\"" + TRACK_URL + "\","
                + "\"artwork_url\":\"https://i1.sndcdn.com/artwork.jpg\","
                + "\"track_authorization\":\"auth-token\","
                + "\"user\":{\"username\":\"Artist\","
                + "\"permalink_url\":\"https://soundcloud.com/artist\"},"
                + "\"media\":{\"transcodings\":[" + transcodings + "]}}");
    }

    private void serveStream(final String preset) {
        responses.put(streamRequestUrl(preset), "{\"url\":\"" + PLAYLIST_URL + "\","
                + "\"licenseAuthToken\":\"" + LICENSE_TOKEN + "\"}");
    }

    @Test
    public void resolvesWidevineStreamAndBuildsStreamInfo() throws Exception {
        serveTrack(transcoding("aac_160k", "cbc-encrypted-hls") + ","
                + transcoding("aac_160k", "ctr-encrypted-hls") + ","
                + transcoding("aac_96k", "ctr-encrypted-hls") + ","
                + transcoding("aac_160k", "hls"));
        serveStream("aac_160k");

        final StreamInfo info = SoundCloudDrmResolver.resolveWithClientId(TRACK_URL, CLIENT_ID);

        assertEquals(1, info.getAudioStreams().size());
        final AudioStream audioStream = info.getAudioStreams().get(0);
        assertEquals("aac_160k", audioStream.getId());
        assertEquals(PLAYLIST_URL, audioStream.getContent());
        assertEquals(DeliveryMethod.HLS, audioStream.getDeliveryMethod());
        assertEquals(MediaFormat.M4A, audioStream.getFormat());
        assertEquals(160, audioStream.getAverageBitrate());

        assertEquals(StreamType.AUDIO_STREAM, info.getStreamType());
        assertEquals("Sweat (I)", info.getName());
        assertEquals("123", info.getId());
        assertEquals(209L, info.getDuration());
        assertEquals("Artist", info.getUploaderName());
        assertEquals(TRACK_URL, info.getUrl());
        assertEquals("https://i1.sndcdn.com/artwork.jpg", info.getThumbnails().get(0).getUrl());

        final DrmStream drmStream = DrmStream.findByPlaylistUrl(PLAYLIST_URL);
        assertNotNull(drmStream);
        assertEquals(SoundCloudDrmResolver.WIDEVINE_LICENSE_URL, drmStream.getLicenseUrl());
        assertEquals(LICENSE_TOKEN, drmStream.getLicenseToken());
    }

    @Test
    public void fallsBackToThe96kStream() throws Exception {
        serveTrack(transcoding("aac_96k", "ctr-encrypted-hls"));
        serveStream("aac_96k");

        final StreamInfo info = SoundCloudDrmResolver.resolveWithClientId(TRACK_URL, CLIENT_ID);

        final AudioStream audioStream = info.getAudioStreams().get(0);
        assertEquals("aac_96k", audioStream.getId());
        assertEquals(96, audioStream.getAverageBitrate());
    }

    @Test
    public void failsWhenOnlyFairPlayAndPlainStreamsAreAvailable() {
        serveTrack(transcoding("aac_160k", "cbc-encrypted-hls") + ","
                + transcoding("aac_160k", "hls"));

        assertThrows(ContentNotAvailableException.class,
                () -> SoundCloudDrmResolver.resolveWithClientId(TRACK_URL, CLIENT_ID));
    }

    @Test
    public void doesNotRegisterStreamsWithoutLicenseToken() {
        final String playlistUrl = PLAYLIST_URL + "&no-token";
        serveTrack(transcoding("aac_160k", "ctr-encrypted-hls"));
        responses.put(streamRequestUrl("aac_160k"), "{\"url\":\"" + playlistUrl + "\"}");

        assertThrows(ContentNotAvailableException.class,
                () -> SoundCloudDrmResolver.resolveWithClientId(TRACK_URL, CLIENT_ID));
        assertNull(DrmStream.findByPlaylistUrl(playlistUrl));
        assertTrue(requests.contains(streamRequestUrl("aac_160k")));
    }
}
