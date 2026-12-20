package com.strada.game.duo;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;
import org.webrtc.DataChannel;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpReceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/**
 * Android WebRTC side of the private drive: the {@code strada1} unreliable,
 * unordered data channel from private-link.js {@code Direct}, with sealed
 * SDP exchange over the relay signal. Implements {@link PrivateLink.Peer};
 * all protocol decisions stay in {@link PrivateLink}.
 */
public final class RtcDirect implements PrivateLink.Peer {
    private static final String TAG = "strada1";
    private static final String STUN = "stun:stun.cloudflare.com:3478";
    private static final long GATHER_TIMEOUT_MS = 2100;

    private static PeerConnectionFactory factory;

    private final PrivateLink link;
    private final SignalCipher cipher;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private PeerConnection pc;
    private DataChannel dc;
    private String id;
    private String stale = "";
    private long last;
    private volatile boolean ready;

    private PeerConnection gathering;
    private Runnable gatherDone;

    private final Runnable gatherTimeout = () -> {
        gathering = null;
        Runnable done = gatherDone;
        gatherDone = null;
        if (done != null) done.run();
    };

    public RtcDirect(Context context, PrivateLink link) {
        this.link = link;
        this.cipher = SignalCipher.forCode(link.code);
        ensureFactory(context);
    }

    private static synchronized void ensureFactory(Context context) {
        if (factory != null) return;
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions
                .builder(context.getApplicationContext())
                .setEnableInternalTracer(false)
                .createInitializationOptions());
        factory = PeerConnectionFactory.builder().createPeerConnectionFactory();
    }

    // ------------------------------------------------------------------ peer

    @Override
    public boolean ready() {
        return ready && dc != null && dc.state() == DataChannel.State.OPEN;
    }

    @Override
    public long last() {
        return last;
    }

    @Override
    public void send(String data) {
        DataChannel channel = dc;
        if (!ready() || channel == null || channel.bufferedAmount() > 4096) return;
        try {
            channel.send(new DataChannel.Buffer(
                    ByteBuffer.wrap(data.getBytes(StandardCharsets.UTF_8)), false));
        } catch (RuntimeException e) {
            close();
        }
    }

    @Override
    public void close() {
        PeerConnection old = pc;
        DataChannel oldDc = dc;
        pc = null;
        dc = null;
        ready = false;
        gathering = null;
        gatherDone = null;
        handler.removeCallbacks(gatherTimeout);
        if (oldDc != null) oldDc.dispose();
        if (old != null) {
            old.close();
            old.dispose();
        }
        link.wake(0);
    }

    // --------------------------------------------------------------- offers

    @Override
    public void offer() {
        if (!link.host || !link.running()) return;
        PeerConnection target = open();
        id = InviteCode.newRoom();
        attach(target, target.createDataChannel(TAG, channelInit()));
        target.createOffer(new SimpleSdp(target) {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                if (target != pc) return;
                target.setLocalDescription(new SimpleSdp(target) {
                    @Override
                    public void onSetSuccess() {
                        publish(target, id);
                    }
                }, sdp);
            }
        }, new MediaConstraints());
    }

    @Override
    public void accept(String signal) {
        if (signal == null || signal.equals(stale) || !link.running()) return;
        stale = signal;
        String json;
        try {
            json = cipher.read(signal);
        } catch (RuntimeException e) {
            return;
        }
        String remoteId;
        String sdp;
        try {
            JSONObject o = new JSONObject(json);
            remoteId = o.getString("id");
            sdp = o.getString("sdp");
        } catch (Exception e) {
            return;
        }
        if (InviteCode.normalizeCode(remoteId).isEmpty() || sdp == null || !link.running()) return;
        if (link.host) {
            if (!remoteId.equals(id) || pc == null
                    || pc.signalingState() != PeerConnection.SignalingState.HAVE_LOCAL_OFFER) return;
            pc.setRemoteDescription(new SimpleSdp(pc) { },
                    new SessionDescription(SessionDescription.Type.ANSWER, sdp));
        } else {
            final PeerConnection target = open();
            id = remoteId;
            target.setRemoteDescription(new SimpleSdp(target) {
                @Override
                public void onSetSuccess() {
                    if (target != pc) return;
                    target.createAnswer(new SimpleSdp(target) {
                        @Override
                        public void onCreateSuccess(SessionDescription answer) {
                            if (target != pc) return;
                            target.setLocalDescription(new SimpleSdp(target) {
                                @Override
                                public void onSetSuccess() {
                                    publish(target, id);
                                }
                            }, answer);
                        }
                    }, new MediaConstraints());
                }
            }, new SessionDescription(SessionDescription.Type.OFFER, sdp));
        }
    }

    private DataChannel.Init channelInit() {
        DataChannel.Init init = new DataChannel.Init();
        init.ordered = false;
        init.maxRetransmits = 0;
        return init;
    }

    private PeerConnection open() {
        close();
        PeerConnection.RTCConfiguration config = new PeerConnection.RTCConfiguration(
                Collections.singletonList(
                        PeerConnection.IceServer.builder(STUN).createIceServer()));
        config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        pc = factory.createPeerConnection(config, observer);
        return pc;
    }

    private void attach(PeerConnection target, DataChannel channel) {
        if (target != pc || channel == null || !TAG.equals(channel.label()) || dc != null) {
            if (channel != null) channel.close();
            return;
        }
        dc = channel;
        channel.registerObserver(new DataChannel.Observer() {
            @Override
            public void onBufferedAmountChange(long previousAmount) {
            }

            @Override
            public void onStateChange() {
                DataChannel.State state = channel.state();
                if (state == DataChannel.State.OPEN && target == pc) {
                    last = System.currentTimeMillis();
                    ready = true;
                    link.clearSignal();
                } else if (state == DataChannel.State.CLOSED && target == pc) {
                    close();
                }
            }

            @Override
            public void onMessage(DataChannel.Buffer buffer) {
                if (target != pc || buffer.binary) return;
                byte[] bytes = new byte[buffer.data.remaining()];
                buffer.data.get(bytes);
                String data = new String(bytes, StandardCharsets.UTF_8);
                if (data.length() > 1800) return;
                if (data.equals("bye")) {
                    link.stop("closed");
                    return;
                }
                if (data.equals(".") || link.receive(data)) last = System.currentTimeMillis();
            }
        });
    }

    private void publish(PeerConnection target, String packetId) {
        whenGathered(target, () -> {
            if (target != pc) return;
            SessionDescription local = pc.getLocalDescription();
            String sdp = local == null ? null : local.description;
            if (sdp == null || !sdp.contains("a=candidate:")) {
                close();
                return;
            }
            String json;
            try {
                JSONObject o = new JSONObject();
                o.put("id", packetId);
                o.put("sdp", sdp);
                json = o.toString();
            } catch (Exception e) {
                close();
                return;
            }
            String packet;
            try {
                packet = cipher.seal(json);
            } catch (RuntimeException e) {
                close();
                return;
            }
            if (target == pc && packet.length() <= 9728 && !ready) link.publishSignal(packet);
        });
    }

    /** Runs {@code done} once ICE gathering completes or after 2100 ms. */
    private void whenGathered(PeerConnection target, Runnable done) {
        if (target.iceGatheringState() == PeerConnection.IceGatheringState.COMPLETE) {
            done.run();
            return;
        }
        gathering = target;
        gatherDone = done;
        handler.postDelayed(gatherTimeout, GATHER_TIMEOUT_MS);
    }

    private final PeerConnection.Observer observer = new PeerConnection.Observer() {
        @Override
        public void onSignalingChange(PeerConnection.SignalingState state) {
        }

        @Override
        public void onIceConnectionChange(PeerConnection.IceConnectionState state) {
        }

        @Override
        public void onConnectionChange(PeerConnection.PeerConnectionState state) {
            if (state == PeerConnection.PeerConnectionState.FAILED
                    || state == PeerConnection.PeerConnectionState.CLOSED) close();
        }

        @Override
        public void onIceConnectionReceivingChange(boolean receiving) {
        }

        @Override
        public void onIceGatheringChange(PeerConnection.IceGatheringState state) {
            if (state == PeerConnection.IceGatheringState.COMPLETE && gatherDone != null) {
                handler.removeCallbacks(gatherTimeout);
                gathering = null;
                Runnable done = gatherDone;
                gatherDone = null;
                done.run();
            }
        }

        @Override
        public void onIceCandidate(IceCandidate candidate) {
        }

        @Override
        public void onIceCandidatesRemoved(IceCandidate[] candidates) {
        }

        @Override
        public void onAddStream(MediaStream stream) {
        }

        @Override
        public void onRemoveStream(MediaStream stream) {
        }

        @Override
        public void onDataChannel(DataChannel channel) {
            attach(pc, channel);
        }

        @Override
        public void onRenegotiationNeeded() {
        }

        @Override
        public void onAddTrack(RtpReceiver receiver, MediaStream[] streams) {
        }
    };

    /** SdpObserver with no-op successes; failures close the live connection. */
    private abstract class SimpleSdp implements SdpObserver {
        private final PeerConnection target;

        SimpleSdp(PeerConnection target) {
            this.target = target;
        }

        @Override
        public void onCreateSuccess(SessionDescription sdp) {
        }

        @Override
        public void onSetSuccess() {
        }

        @Override
        public void onCreateFailure(String message) {
            if (target == pc) close();
        }

        @Override
        public void onSetFailure(String message) {
            if (target == pc) close();
        }
    }
}
