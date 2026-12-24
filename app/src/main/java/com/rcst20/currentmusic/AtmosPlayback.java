package com.rcst20.currentmusic;

import android.content.Context;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Handler;
import android.util.Pair;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.audio.AudioCapabilities;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;

import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Sends the original E-AC-3 JOC audio to Android's decoder or an Atmos audio route. */
@UnstableApi
final class AtmosPlayback {
    private static final Format JOC_FORMAT = new Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC).setSampleRate(48000).setChannelCount(6).build();
    private static final AudioAttributes ATTRIBUTES = new AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build();

    private final Context context;
    private final AudioManager audioManager;
    private final Handler main;
    private final Map<Integer, Session> sessions = new HashMap<>();
    private Session active;
    private WebMessagePort port;
    private Boolean decoder;

    AtmosPlayback(Context context, Handler main) {
        this.context = context.getApplicationContext();
        this.audioManager = context.getSystemService(AudioManager.class);
        this.main = main;
    }

    private boolean hasDecoder() {
        if (decoder == null) {
            decoder = false;
            for (MediaCodecInfo codec : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (codec.isEncoder()) continue;
                for (String type : codec.getSupportedTypes()) {
                    if (MimeTypes.AUDIO_E_AC3_JOC.equalsIgnoreCase(type)) {
                        decoder = true;
                        return true;
                    }
                }
            }
        }
        return decoder;
    }

    private boolean hasAtmosOutput() {
        return hasDecoder() || supportsJocPassthrough(JOC_FORMAT);
    }

    private boolean supportsJocPassthrough(Format format) {
        Pair<Integer, Integer> route = AudioCapabilities.getCapabilities(context, ATTRIBUTES, null)
                .getEncodingAndChannelConfigForPassthrough(format, ATTRIBUTES);
        return route != null && route.first == C.ENCODING_E_AC3_JOC;
    }

    void connect(WebMessagePort channel) {
        close();
        port = channel;
        port.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
            @Override
            public void onMessage(WebMessagePort source, WebMessage message) {
                if (source == port) command(message.getData());
            }
        }, main);
        if (audioManager != null) audioManager.registerAudioDeviceCallback(devices, main);
        refreshOutput();
    }

    void close() {
        main.removeCallbacks(ticker);
        for (Session session : sessions.values()) session.player.release();
        sessions.clear();
        active = null;
        if (port != null) {
            if (audioManager != null) audioManager.unregisterAudioDeviceCallback(devices);
            port.close();
            port = null;
        }
    }

    private final AudioDeviceCallback devices = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] added) { refreshOutput(); }
        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) { refreshOutput(); }
    };

    private void refreshOutput() {
        if (port == null) return;
        boolean supported = hasAtmosOutput();
        send(0, "capability", supported ? 1 : 0, 0, 0);
        if (!supported) {
            for (Session session : sessions.values().toArray(new Session[0])) {
                if (!session.ready || session.player.getPlayWhenReady()) fail(session);
            }
        }
    }

    private void command(String data) {
        if (data == null || data.length() > 2048) return;
        try {
            JSONObject command = new JSONObject(data);
            int id = command.getInt("id");
            if (id <= 0) return;
            String action = command.getString("action");
            if ("prepare".equals(action)) {
                prepare(id, command.getString("url"));
                return;
            }
            Session session = sessions.get(id);
            if (session == null) return;
            switch (action) {
                case "release":
                    release(session);
                    break;
                case "seek":
                    session.player.seekTo(Math.max(0, command.getInt("position")));
                    break;
                case "settings":
                    session.player.setVolume((float) Math.max(0, Math.min(1, command.getDouble("volume"))));
                    if (hasDecoder()) {
                        session.player.setPlaybackSpeed((float) Math.max(0.5, Math.min(2, command.getDouble("speed"))));
                    }
                    break;
                case "play":
                    if (!hasAtmosOutput()) {
                        fail(session);
                        break;
                    }
                    if (active != null && active != session) active.player.pause();
                    active = session;
                    session.player.play();
                    break;
                case "pause":
                    session.player.pause();
                    break;
                default:
                    break;
            }
        } catch (JSONException | IllegalArgumentException ignored) {
            // Ignore malformed bridge messages.
        }
    }

    private static boolean isTicketUrl(String value) {
        try {
            URI url = URI.create(value);
            return "https".equals(url.getScheme()) && url.getHost() != null
                    && url.getRawUserInfo() == null && url.getRawQuery() == null && url.getRawFragment() == null
                    && url.getRawPath().matches("/(?:[A-Za-z0-9_.~-]+/)*bilibili/media/[A-Za-z0-9_-]{32}");
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    private void prepare(int id, String url) {
        if (sessions.containsKey(id)) return;
        if (!hasAtmosOutput() || sessions.size() >= 2 || !isTicketUrl(url)) {
            send(id, "error", 0, 0, 0);
            return;
        }
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(context) {
            @Override
            protected AudioSink buildAudioSink(Context context, boolean floatOutput, boolean playbackParameters) {
                AudioSink sink = super.buildAudioSink(context, floatOutput, playbackParameters);
                return new ForwardingAudioSink(sink) {
                    @Override
                    public boolean supportsFormat(Format format) {
                        return getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED;
                    }

                    @Override
                    public int getFormatSupport(Format format) {
                        if (MimeTypes.AUDIO_E_AC3_JOC.equals(format.sampleMimeType) && !supportsJocPassthrough(format)) {
                            return AudioSink.SINK_FORMAT_UNSUPPORTED;
                        }
                        return super.getFormatSupport(format);
                    }

                    @Override
                    public void configure(AudioSinkConfig config) throws ConfigurationException {
                        if (MimeTypes.AUDIO_E_AC3_JOC.equals(config.format.sampleMimeType)
                                && !supportsJocPassthrough(config.format)) {
                            throw new ConfigurationException("The Atmos output route has changed", config.format);
                        }
                        super.configure(config);
                    }
                };
            }
        }.setMediaCodecSelector((mime, secure, tunnel) -> MimeTypes.AUDIO_E_AC3.equals(mime)
                        ? Collections.emptyList()
                        : MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunnel));
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(false);
        ExoPlayer player = new ExoPlayer.Builder(context, renderers)
                .setAudioAttributes(ATTRIBUTES, true).setHandleAudioBecomingNoisy(true).build();
        Session session = new Session(id, player);
        sessions.put(id, session);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (!current(session)) return;
                if (playbackState == Player.STATE_READY && !session.ready) {
                    if (!selectedAtmosTrack(player.getCurrentTracks())) {
                        fail(session);
                        return;
                    }
                    session.ready = true;
                    state(session, "ready");
                } else if (playbackState == Player.STATE_BUFFERING && session.ready) {
                    state(session, "waiting");
                } else if (playbackState == Player.STATE_ENDED) {
                    state(session, "ended");
                }
            }

            @Override
            public void onIsPlayingChanged(boolean playing) {
                if (!playing || !current(session)) return;
                state(session, "playing");
                main.removeCallbacks(ticker);
                main.postDelayed(ticker, 250);
            }

            @Override
            public void onPlayWhenReadyChanged(boolean ready, int reason) {
                if (!current(session) || ready) return;
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                        || reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                    state(session, "focuslost");
                }
                state(session, "pause");
            }

            @Override
            public void onPositionDiscontinuity(Player.PositionInfo old, Player.PositionInfo position, int reason) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) state(session, "seeked");
            }

            @Override
            public void onPlayerError(PlaybackException error) { fail(session); }
        });
        player.setMediaSource(new ProgressiveMediaSource.Factory(http).createMediaSource(MediaItem.fromUri(url)));
        player.prepare();
    }

    private static boolean selectedAtmosTrack(Tracks tracks) {
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSelected(i)) {
                    return MimeTypes.AUDIO_E_AC3_JOC.equals(group.getTrackFormat(i).sampleMimeType);
                }
            }
        }
        return false;
    }

    private boolean current(Session session) {
        return sessions.get(session.id) == session;
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            Session session = active;
            if (session == null) return;
            if (session.player.isPlaying()) state(session, "timeupdate");
            if (session.player.getPlayWhenReady() && session.player.getPlaybackState() != Player.STATE_ENDED) {
                main.postDelayed(this, 250);
            }
        }
    };

    private void release(Session session) {
        sessions.remove(session.id);
        if (active == session) {
            active = null;
            main.removeCallbacks(ticker);
        }
        session.player.release();
    }

    private void fail(Session session) {
        if (!current(session)) return;
        state(session, "error");
        main.post(() -> { if (current(session)) release(session); });
    }

    private void state(Session session, String event) {
        if (!current(session)) return;
        long duration = session.player.getDuration();
        send(session.id, event, session.player.getCurrentPosition(),
                duration == C.TIME_UNSET ? 0 : duration, session.player.getBufferedPercentage());
    }

    private void send(int id, String event, long position, long duration, int buffer) {
        if (port == null) return;
        String value = "[" + id + ",\"" + event + "\"," + position + "," + duration + "," + buffer + "]";
        try { port.postMessage(new WebMessage(value)); }
        catch (IllegalStateException ignored) { /* The page was closed. */ }
    }

    private static final class Session {
        final int id;
        final ExoPlayer player;
        boolean ready;

        Session(int id, ExoPlayer player) {
            this.id = id;
            this.player = player;
        }
    }
}
