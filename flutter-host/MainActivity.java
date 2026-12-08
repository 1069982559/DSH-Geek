package com.dshtermux;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import dev.dshgeek.probe.AgentTurn;
import dev.dshgeek.probe.CredentialStore;
import io.flutter.embedding.android.FlutterActivity;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.plugin.common.MethodChannel;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;

public final class MainActivity extends FlutterActivity {
    // Also exclude concurrent launcher instances while a cancelled request is unwinding.
    private static final Semaphore TURN_SLOT = new Semaphore(1);
    private final Handler main = new Handler(Looper.getMainLooper());
    private MethodChannel workspace;
    private Turn active;
    private boolean resumed;

    @Override protected void onCreate(Bundle state) {
        // Only a fixed local entrypoint is exposed by this exported launcher.
        setIntent(new Intent(this, MainActivity.class));
        super.onCreate(state);
    }

    @Override public void configureFlutterEngine(FlutterEngine engine) {
        workspace = new MethodChannel(engine.getDartExecutor().getBinaryMessenger(),
                "com.dshtermux/workspace");
        workspace.setMethodCallHandler((call, result) -> {
            switch (call.method) {
            case "openWorkspace":
                startActivity(new Intent().setClassName(this, "dev.dshgeek.probe.DemoActivity"));
                result.success(null);
                break;
            case "hasCredential":
                try { result.success(CredentialStore.has(this)); }
                catch (RuntimeException e) { result.error("failed", null, null); }
                break;
            case "sendTurn":
                if (!resumed) {
                    result.error("cancelled", null, null);
                } else if (!TURN_SLOT.tryAcquire()) {
                    result.error("busy", null, null);
                } else {
                    Turn turn = new Turn(result);
                    active = turn;
                    new Thread(() -> turn.run(call.arguments), "workspace-turn").start();
                }
                break;
            case "cancelTurn":
                cancelTurn();
                result.success(null);
                break;
            default:
                result.notImplemented();
            }
        });
    }

    private static String text(Object value) {
        if (!(value instanceof String)) throw new IllegalArgumentException();
        String s = (String)value;
        if (s.length() > 8192 || s.trim().isEmpty()) throw new IllegalArgumentException();
        return s;
    }

    private final class Turn implements AgentTurn.Hooks {
        final MethodChannel.Result result;
        final CountDownLatch answered = new CountDownLatch(1);
        volatile boolean cancelled;
        volatile HttpsURLConnection network;
        boolean approved, denied;

        Turn(MethodChannel.Result result) { this.result = result; }

        void run(Object arguments) {
            String reply = null, error = "failed";
            try {
                Map<?, ?> args = (Map<?, ?>)arguments;
                String message = text(args.get("message"));
                List<?> entries = (List<?>)args.get("history");
                if (entries.size() % 2 != 0) throw new IllegalArgumentException();
                JSONArray history = new JSONArray();
                for (int i = Math.max(0, entries.size() - 16); i < entries.size(); i++) {
                    Map<?, ?> entry = (Map<?, ?>)entries.get(i);
                    String role = i % 2 == 0 ? "user" : "assistant";
                    if (!role.equals(entry.get("role"))) throw new IllegalArgumentException();
                    history.put(new JSONObject().put("role", role).put("content", text(entry.get("content"))));
                }
                String key = CredentialStore.load(MainActivity.this);
                if (key == null) error = "no_key";
                else reply = AgentTurn.run(key, "deepseek-flash", history, message,
                        new File(getFilesDir().getCanonicalFile(), "home/projects/demo"), this);
            } catch (Exception ignored) {
                // Do not expose keystore, network, or malformed payload details.
            } finally {
                String code = error, answer = reply;
                main.post(() -> {
                    TURN_SLOT.release();
                    if (active != this) return;
                    active = null;
                    if (cancelled) return; // cancelTurn already settled the caller.
                    if (answer == null) result.error(code, null, null);
                    else {
                        Map<String, String> response = new HashMap<>();
                        response.put("status", denied ? "denied" : "reply");
                        response.put("text", answer);
                        result.success(response);
                    }
                });
            }
        }

        @Override public boolean cancelled() { return cancelled; }

        @Override public void connection(HttpsURLConnection c) { network = c; }

        @Override public boolean approve(String name) throws InterruptedException {
            long deadline = SystemClock.elapsedRealtime() + 60000;
            main.post(() -> {
                if (active != this || cancelled || !resumed || SystemClock.elapsedRealtime() >= deadline) return;
                workspace.invokeMethod("approveRead", Collections.singletonMap("name", name), new MethodChannel.Result() {
                    @Override public void success(Object value) {
                        if (active != Turn.this || cancelled || !resumed || answered.getCount() == 0 ||
                                SystemClock.elapsedRealtime() >= deadline) return;
                        approved = Boolean.TRUE.equals(value);
                        answered.countDown();
                    }
                    @Override public void error(String code, String message, Object details) { success(false); }
                    @Override public void notImplemented() { success(false); }
                });
            });
            boolean received = answered.await(deadline - SystemClock.elapsedRealtime(), TimeUnit.MILLISECONDS);
            if (!received) main.post(() -> {
                if (active == this && !cancelled) workspace.invokeMethod("dismissApproval", null);
            });
            denied = !received || cancelled || !approved;
            return !denied;
        }
    }

    private void cancelTurn() {
        Turn turn = active;
        if (turn == null || turn.cancelled) return;
        turn.cancelled = true;
        turn.answered.countDown();
        HttpsURLConnection network = turn.network;
        if (network != null) new Thread(network::disconnect, "workspace-disconnect").start();
        workspace.invokeMethod("dismissApproval", null);
        turn.result.error("cancelled", null, null);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
    }

    @Override protected void onPause() {
        resumed = false;
        cancelTurn();
        super.onPause();
    }

    @Override public void cleanUpFlutterEngine(FlutterEngine engine) {
        cancelTurn();
        workspace.setMethodCallHandler(null);
        workspace = null;
        super.cleanUpFlutterEngine(engine);
    }
}
