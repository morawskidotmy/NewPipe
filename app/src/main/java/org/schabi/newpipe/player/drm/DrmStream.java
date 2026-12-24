package org.schabi.newpipe.player.drm;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A stream which is protected by a DRM scheme, e.g. a SoundCloud track which is only offered as
 * Widevine-encrypted HLS streams.
 *
 * <p>
 * The extractor doesn't expose DRM-protected streams, so the streams which are resolved by
 * {@link SoundCloudDrmResolver} are registered here: when the media source of a stream is built,
 * the player looks the stream up by the URL of its HLS playlist to create a DRM-enabled media
 * source for it.
 * </p>
 */
public final class DrmStream {
    /**
     * The maximum number of registered streams, so that the registry cannot grow without bounds.
     * Old streams are dropped when it is reached, they are resolved again when needed.
     */
    private static final int MAX_REGISTERED_STREAMS = 50;

    private static final Map<String, DrmStream> REGISTRY = new ConcurrentHashMap<>();

    @NonNull
    private final String playlistUrl;
    @NonNull
    private final String licenseUrl;
    @NonNull
    private final String licenseToken;

    public DrmStream(@NonNull final String playlistUrl,
                     @NonNull final String licenseUrl,
                     @NonNull final String licenseToken) {
        this.playlistUrl = playlistUrl;
        this.licenseUrl = licenseUrl;
        this.licenseToken = licenseToken;
    }

    /**
     * Registers this stream, so that a DRM-enabled media source is built for its playlist.
     */
    public void register() {
        if (REGISTRY.size() >= MAX_REGISTERED_STREAMS) {
            REGISTRY.clear();
        }
        REGISTRY.put(playlistUrl, this);
    }

    /**
     * @param playlistUrl the URL of the HLS playlist of a stream
     * @return the registered DRM stream which has this playlist URL, or {@code null} if the stream
     * is not protected by DRM
     */
    @Nullable
    public static DrmStream findByPlaylistUrl(@NonNull final String playlistUrl) {
        return REGISTRY.get(playlistUrl);
    }

    /**
     * @return the URL of the HLS playlist of the stream
     */
    @NonNull
    public String getPlaylistUrl() {
        return playlistUrl;
    }

    /**
     * @return the URL of the license server of the stream, to which the license token is added
     */
    @NonNull
    public String getLicenseUrl() {
        return licenseUrl;
    }

    /**
     * @return the token which authorizes the license request of the stream
     */
    @NonNull
    public String getLicenseToken() {
        return licenseToken;
    }
}
