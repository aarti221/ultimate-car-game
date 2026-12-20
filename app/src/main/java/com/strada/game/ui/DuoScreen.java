package com.strada.game.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.strada.game.GameActivity;
import com.strada.game.duo.InviteCode;
import com.strada.game.duo.PrivateLink;
import com.strada.game.duo.RelayTransport;
import com.strada.game.duo.RtcDirect;
import com.strada.game.save.SettingsManager;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Private two-driver lobby (duo.js): host an invitation or join with a code,
 * check the four-digit pin on both screens, then start the paired drive.
 * The relay URL is configurable because the APK has no web origin to
 * inherit /api/drive from.
 */
public final class DuoScreen {
    private DuoScreen() {}

    public static void show(Activity activity, SettingsManager settings) {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * activity.getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        EditText relay = new EditText(activity);
        relay.setHint("Relay URL, e.g. http://192.168.1.20:8088");
        relay.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        relay.setText(settings.relayUrl());
        root.addView(relay);

        EditText code = new EditText(activity);
        code.setHint("Invitation code (join)");
        code.setInputType(InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        root.addView(code);

        TextView invite = new TextView(activity);
        invite.setTextSize(16);
        root.addView(invite);

        TextView pin = new TextView(activity);
        pin.setTextSize(22);
        root.addView(pin);

        TextView status = new TextView(activity);
        status.setTextSize(13);
        root.addView(status);

        Button host = new Button(activity);
        host.setText("Host invitation");
        root.addView(host);
        Button join = new Button(activity);
        join.setText("Join with code");
        root.addView(join);
        Button admit = new Button(activity);
        admit.setText("Start together");
        admit.setEnabled(false);
        root.addView(admit);
        Button drive = new Button(activity);
        drive.setText("Drive");
        drive.setEnabled(false);
        root.addView(drive);
        Button leave = new Button(activity);
        leave.setText("Leave");
        root.addView(leave);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(root);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Private drive")
                .setView(scroll)
                .setNegativeButton("Close", null)
                .create();

        Lobby lobby = new Lobby(activity, settings, dialog, relay, invite, pin, status, admit, drive);
        host.setOnClickListener(v -> lobby.host());
        join.setOnClickListener(v -> lobby.join(code.getText().toString()));
        admit.setOnClickListener(v -> lobby.admit());
        drive.setOnClickListener(v -> lobby.drive());
        leave.setOnClickListener(v -> lobby.leave());
        dialog.setOnDismissListener(d -> lobby.leave());
        dialog.show();
    }

    /** Runs one lobby link on a background thread. */
    private static final class Lobby implements PrivateLink.Hooks {
        private final Activity activity;
        private final SettingsManager settings;
        private final AlertDialog dialog;
        private final EditText relayField;
        private final TextView invite, pinView, status;
        private final Button admit, drive;
        private ExecutorService io = Executors.newSingleThreadExecutor();
        private final Handler main = new Handler(Looper.getMainLooper());
        private PrivateLink link;
        private RelayTransport transport;
        private RtcDirect peer;
        private String code;
        private int seat;
        private String key;
        private final Runnable ticker = new Runnable() {
            @Override
            public void run() {
                if (link == null) return;
                io.execute(() -> {
                    PrivateLink l = link;
                    if (l != null) l.tick();
                });
                main.postDelayed(this, 120);
            }
        };

        Lobby(Activity activity, SettingsManager settings, AlertDialog dialog, EditText relayField,
              TextView invite, TextView pinView, TextView status, Button admit, Button drive) {
            this.activity = activity;
            this.settings = settings;
            this.dialog = dialog;
            this.relayField = relayField;
            this.invite = invite;
            this.pinView = pinView;
            this.status = status;
            this.admit = admit;
            this.drive = drive;
        }

        void host() {
            code = InviteCode.newRoom();
            seat = 0;
            key = InviteCode.newTicket();
            if (settings.hostPass().isEmpty()) settings.setHostPass(InviteCode.newTicket());
            begin("create");
        }

        void join(String typed) {
            String value = InviteCode.normalizeCode(typed);
            if (value.isEmpty()) {
                status.setText("Enter the 12 characters from the host.");
                return;
            }
            code = value;
            seat = 1;
            key = InviteCode.newTicket();
            begin("join");
        }

        private void begin(String op) {
            leave();
            if (io.isShutdown()) io = Executors.newSingleThreadExecutor();
            String relay = relayField.getText().toString().trim();
            settings.setRelayUrl(relay);
            if (relay.isEmpty()) {
                status.setText("Set the relay URL first (the /api/drive server).");
                return;
            }
            transport = new RelayTransport(relay);
            link = new PrivateLink(code, seat, key, true, this);
            transport.attach(link);
            Map<String, Object> extras = new LinkedHashMap<>();
            extras.put("host", settings.hostPass());
            Map<String, Object> setup = new LinkedHashMap<>();
            setup.put("sector", 0L);
            setup.put("car", (long) settings.selectedCar());
            extras.put("setup", setup);
            transport.extras().putAll(extras);
            status.setText("Connecting…");
            io.execute(() -> {
                try {
                    link.begin(op);
                    refresh();
                } catch (PrivateLink.LinkError e) {
                    post(e.reason.equals("busy")
                            ? "A drive is already open for this invitation."
                            : "Could not reach the lobby (" + e.reason + ").");
                    closeLink();
                }
            });
            main.postDelayed(ticker, 120);
        }

        void admit() {
            io.execute(() -> {
                try {
                    link.admit();
                } catch (PrivateLink.LinkError e) {
                    post("Could not start: " + e.reason);
                }
                refresh();
            });
        }

        void drive() {
            PrivateLink l = link;
            if (l == null || l.start() == 0) return;
            // Hand the seat over: stop locally without closing the room.
            // Clear the field first so the dialog's dismiss listener does
            // not run leave() and close the room the game is resuming.
            link = null;
            main.removeCallbacks(ticker);
            Intent intent = new Intent(activity, GameActivity.class)
                    .putExtra(GameActivity.EXTRA_PAIR, true)
                    .putExtra(GameActivity.EXTRA_PAIR_RELAY, relayField.getText().toString().trim())
                    .putExtra(GameActivity.EXTRA_PAIR_CODE, code)
                    .putExtra(GameActivity.EXTRA_PAIR_SEAT, seat)
                    .putExtra(GameActivity.EXTRA_PAIR_KEY, key);
            io.execute(() -> l.stop(null));
            dialog.dismiss();
            activity.startActivity(intent);
        }

        void leave() {
            main.removeCallbacks(ticker);
            PrivateLink l = link;
            link = null;
            if (l != null && !io.isShutdown()) {
                io.execute(l::leave);
                io.shutdown();
            }
            if (peer != null) {
                peer.close();
                peer = null;
            }
            invite.setText("");
            pinView.setText("");
            admit.setEnabled(false);
            drive.setEnabled(false);
        }

        private void closeLink() {
            PrivateLink l = link;
            link = null;
            main.removeCallbacks(ticker);
            if (l != null) io.execute(() -> l.stop(null));
        }

        private void refresh() {
            main.post(() -> {
                PrivateLink l = link;
                if (l == null) return;
                invite.setText(l.seat == 0 ? "Invitation " + InviteCode.roomText(l.code) : "");
                pinView.setText(l.pin() >= 0 ? "Check both screens: " + PrivateLink.pairText(l.pin()) : "");
                admit.setEnabled(l.host && l.pin() >= 0 && l.start() == 0);
                drive.setEnabled(l.start() != 0);
                boolean fast = l.peerHandle() != null && l.peerHandle().ready();
                status.setText(l.start() != 0
                        ? (fast ? "Connected - tap Drive" : "Both cars ready - tap Drive")
                        : l.pin() >= 0 ? (l.host ? "Start only if the other driver sees these digits."
                                                : "Show these digits to the host.")
                        : l.seat == 0 ? "Waiting for the other driver…" : "Waiting for the host…");
            });
        }

        private void post(String text) {
            main.post(() -> status.setText(text));
        }

        // ------------------------------------------------------------ hooks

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
            refresh();
        }

        @Override
        public boolean receive(String frame, long clock) {
            return false;
        }

        @Override
        public String frame(long clock) {
            return null;
        }

        @Override
        public void changed() {
            refresh();
        }

        @Override
        public void end(String reason) {
            post("Drive ended: " + reason);
        }

        @Override
        public PrivateLink.Peer peer(PrivateLink link) {
            peer = new RtcDirect(activity, link);
            return peer;
        }
    }
}
