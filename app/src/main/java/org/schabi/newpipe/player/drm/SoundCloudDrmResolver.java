package org.schabi.newpipe.player.drm;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.services.soundcloud.SoundcloudParsingHelper;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.List;

import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Resolves SoundCloud tracks which are protected by DRM, e.g. licensed tracks which are only
 * offered as encrypted HLS streams.
 *
 * <p>
 * The extractor only returns unencrypted streams, so a track which is only available as encrypted
 * streams can't be resolved by it. SoundCloud offers such tracks as FairPlay-encrypted streams
 * (which can't be played on Android) and as Widevine-encrypted streams (SAMPLE-AES-CTR in an
 * fMP4 HLS stream), which are the ones resolved here. Playing them requires the Widevine DRM
 * system of the device and a license from SoundCloud's license server, which is requested with
 * the license token returned along with the stream URL.
 * </p>
 */
public final class SoundCloudDrmResolver {
    /**
     * The license server of SoundCloud, to which the license token is passed as the
     * {@code license_token} query parameter.
     */
    public static final String WIDEVINE_LICENSE_URL =
            "https://license.media-streaming.soundcloud.cloud/playback/widevine";

    private static final String API_V2_URL = "https://api-v2.soundcloud.com";
    private static final String CTR_ENCRYPTED_HLS_PROTOCOL = "ctr-encrypted-hls";
    private static final String PREFERRED_PRESET = "aac_160k";
    private static final String FALLBACK_PRESET = "aac_96k";

    private SoundCloudDrmResolver() {
        // no instance
    }

    /**
     * Resolves the DRM-protected stream of the given SoundCloud track.
     *
     * @param trackUrl the URL of the SoundCloud track
     * @return a {@link Single} which emits the stream info of the track, whose audio stream is the
     * DRM-protected HLS stream, and which is registered in {@link DrmStream}
     */
    @NonNull
    public static Single<StreamInfo> resolve(@NonNull final String trackUrl) {
        return Single.fromCallable(() -> resolveWithClientId(trackUrl,
                        SoundcloudParsingHelper.clientId()))
                .subscribeOn(Schedulers.io());
    }

    // Same as resolve(String), with an already known SoundCloud API client id.
    @NonNull
    static StreamInfo resolveWithClientId(@NonNull final String trackUrl,
                                          @NonNull final String clientId)
            throws IOException, ReCaptchaException, ExtractionException {
        final Downloader downloader = NewPipe.getDownloader();
        final JsonObject track = fetchJson(downloader, API_V2_URL + "/resolve?url="
                + encode(trackUrl) + "&client_id=" + encode(clientId));

        final JsonObject transcoding = findDrmTranscoding(track);
        if (transcoding == null) {
            throw new ContentNotAvailableException(
                    "The SoundCloud track has no DRM-protected stream which can be played: "
                            + trackUrl);
        }

        final String trackAuthorization = track.getString("track_authorization", "");
        final JsonObject stream = fetchJson(downloader, transcoding.getString("url", "")
                + "?client_id=" + encode(clientId)
                + "&track_authorization=" + encode(trackAuthorization));

        final String playlistUrl = stream.getString("url", "");
        if (playlistUrl.isEmpty()) {
            throw new IOException("No playlist URL was returned for the DRM stream");
        }
        final String licenseToken = stream.getString("licenseAuthToken", "");
        if (licenseToken.isEmpty()) {
            throw new ContentNotAvailableException(
                    "No license token was returned for the DRM stream of " + trackUrl);
        }

        new DrmStream(playlistUrl, WIDEVINE_LICENSE_URL, licenseToken).register();
        return buildStreamInfo(trackUrl, track, transcoding, playlistUrl);
    }

    @Nullable
    private static JsonObject findDrmTranscoding(@NonNull final JsonObject track) {
        final JsonObject media = track.getObject("media");
        if (media == null) {
            return null;
        }
        final JsonArray transcodings = media.getArray("transcodings");
        if (transcodings == null) {
            return null;
        }

        JsonObject fallback = null;
        for (final Object object : transcodings) {
            if (!(object instanceof JsonObject)) {
                continue;
            }
            final JsonObject transcoding = (JsonObject) object;
            final JsonObject format = transcoding.getObject("format");
            if (format == null
                    || !CTR_ENCRYPTED_HLS_PROTOCOL.equals(format.getString("protocol"))) {
                continue;
            }

            final String preset = transcoding.getString("preset", "");
            if (PREFERRED_PRESET.equals(preset)) {
                return transcoding;
            }
            if (FALLBACK_PRESET.equals(preset)) {
                fallback = transcoding;
            } else if (fallback == null) {
                fallback = transcoding;
            }
        }
        return fallback;
    }

    @NonNull
    private static StreamInfo buildStreamInfo(@NonNull final String trackUrl,
                                              @NonNull final JsonObject track,
                                              @NonNull final JsonObject transcoding,
                                              @NonNull final String playlistUrl) {
        final String preset = transcoding.getString("preset", PREFERRED_PRESET);
        final AudioStream audioStream = new AudioStream.Builder()
                .setId(preset)
                .setContent(playlistUrl, true)
                .setMediaFormat(MediaFormat.M4A)
                .setDeliveryMethod(DeliveryMethod.HLS)
                .setAverageBitrate(getBitrate(preset))
                .build();

        final StreamInfo info = new StreamInfo(
                ServiceList.SoundCloud.getServiceId(),
                trackUrl,
                track.getString("permalink_url", trackUrl),
                StreamType.AUDIO_STREAM,
                String.valueOf(track.getLong("id")),
                track.getString("title", ""),
                0);
        info.setDuration(track.getLong("duration") / 1000);
        info.setAudioStreams(List.of(audioStream));

        final JsonObject user = track.getObject("user");
        if (user != null) {
            info.setUploaderName(user.getString("username", ""));
            info.setUploaderUrl(user.getString("permalink_url", ""));
        }

        final String artworkUrl = track.getString("artwork_url", "");
        final String thumbnailUrl = !artworkUrl.isEmpty() || user == null
                ? artworkUrl : user.getString("avatar_url", "");
        if (!thumbnailUrl.isEmpty()) {
            info.setThumbnails(List.of(new Image(thumbnailUrl,
                    Image.HEIGHT_UNKNOWN, Image.WIDTH_UNKNOWN, Image.ResolutionLevel.UNKNOWN)));
        }

        return info;
    }

    private static int getBitrate(@NonNull final String preset) {
        if (preset.contains("160")) {
            return 160;
        } else if (preset.contains("96")) {
            return 96;
        }
        return AudioStream.UNKNOWN_BITRATE;
    }

    @NonNull
    private static JsonObject fetchJson(@NonNull final Downloader downloader,
                                        @NonNull final String url)
            throws IOException, ReCaptchaException {
        final Response response = downloader.get(url);
        if (response.responseCode() != 200) {
            throw new IOException("Invalid response code " + response.responseCode()
                    + " for " + url);
        }
        try {
            return JsonParser.object().from(response.responseBody());
        } catch (final JsonParserException e) {
            throw new IOException("Could not parse the response of " + url, e);
        }
    }

    @NonNull
    private static String encode(@NonNull final String value) throws IOException {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (final UnsupportedEncodingException e) {
            throw new IOException(e);
        }
    }
}
