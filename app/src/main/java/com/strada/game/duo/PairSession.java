package com.strada.game.duo;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.strada.game.engine.GameEngine;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs the private-drive link for one game session: the PrivateLink request
 * loop on a background thread, the 45 ms direct-frame pump, and the WebRTC
 * data channel. The GL thread and this class only exchange frames through
 * PairManager's mailbox (offer/snapshot), so vehicle state is never touched
 * from two threads.
 */
public final class PairSession {
    /** Receives short status lines for the game overlay/toast. */
    public interface Status {
        void onStatus(String text);
    }

    private final Context context;
    private final GameEngine engine;
    private final String relay;
    private final String code;
    private final String key;
    private final int seat;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private PrivateLink link;
    private RelayTransport transport;
    private Status status;
    private boolean started;
    private volatile boolean paused;

    public PairSession(Context context, GameEngine engine, String relay, String code,
                       int seat, String key) {
        this.context = context.getApplicationContext();
        this.engine = engine;
        this.relay = relay;
        this.code = code;
        this.seat = seat;
        this.key = key;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public void start() {
        if (started) return;
        started = true;
        io.execute(() -> {
            transport = new RelayTransport(relay);
            link = new PrivateLink(code, seat, key, true, hooks);
            transport.attach(link);
            try {
                link.begin("resume");
                post("Linked");
            } catch (PrivateLink.LinkError e) {
                post("Lobby: " + e.reason);
            }
        });
        main.postDelayed(ticker, 45);
    }

    public void pause() {
        paused = true;
    }

    public void resume() {
        paused = false;
    }

    public void stop() {
        started = false;
        main.removeCallbacks(ticker);
        io.execute(() -> {
            if (link != null) link.leave();
        });
        io.shutdown();
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            io.execute(() -> {
                PrivateLink l = link;
                if (l != null) {
                    l.tick();
                    l.transmit();
                }
            });
            main.postDelayed(this, 45);
        }
    };

    private final PrivateLink.Hooks hooks = new PrivateLink.Hooks() {
        @Override
        public long now() {
            return System.currentTimeMillis();
        }

        @Override
        public PrivateLink.Row call(String op, Integer pin, String signal, String frame)
                throws PrivateLink.LinkError {
            return transport.call(op, pin, signal, frame);
        }

        @Override
        public void start(PrivateLink.Row row) {
            post("Drive started");
        }

        @Override
        public boolean receive(String frame, long clock) {
            engine.pair.offer(frame);
            return true;
        }

        @Override
        public String frame(long clock) {
            return engine.pair.snapshot();
        }

        @Override
        public void changed() {
        }

        @Override
        public void end(String reason) {
            post("Drive ended: " + reason);
        }

        @Override
        public PrivateLink.Peer peer(PrivateLink link) {
            return new RtcDirect(context, link);
        }
    };

    private void post(String text) {
        main.post(() -> {
            if (status != null) status.onStatus(text);
        });
    }
}
