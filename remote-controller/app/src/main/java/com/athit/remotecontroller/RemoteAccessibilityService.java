package com.athit.remotecontroller;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RemoteAccessibilityService extends AccessibilityService {
    private static final String API = "https://remote-controller-relay-api-production.up.railway.app";
    private static RemoteAccessibilityService instance;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private boolean polling = false;
    private final Runnable pollLoop = new Runnable() {
        @Override public void run() {
            if (!polling) return;
            if (!network.isShutdown()) network.execute(() -> pollCommands());
            handler.postDelayed(this, 1800);
        }
    };

    @Override public void onServiceConnected() {
        instance = this;
        polling = true;
        handler.removeCallbacks(pollLoop);
        handler.post(pollLoop);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() {
        polling = false; handler.removeCallbacks(pollLoop);
        if (instance == this) instance = null;
        network.shutdownNow();
        super.onDestroy();
    }

    public static boolean isAvailable() { return instance != null; }

    public static boolean tap(float x, float y, GestureResultCallback callback) {
        return instance != null && instance.gesture(x, y, x, y, 80, callback);
    }

    private boolean gesture(float x, float y, float x2, float y2, long duration, GestureResultCallback callback) {
        if (x < 0 || y < 0 || x2 < 0 || y2 < 0) return false;
        Path path = new Path(); path.moveTo(x, y); if (x == x2 && y == y2) { path.lineTo(x + 1f, y + 1f); } else { path.lineTo(x2, y2); }
        GestureDescription gesture = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, Math.max(60, Math.min(duration, 5000)))).build();
        return dispatchGesture(gesture, callback, handler);
    }

    private void pollCommands() {
        String deviceId = getSharedPreferences("remote", MODE_PRIVATE).getString("deviceId", null);
        String token = getSharedPreferences("remote", MODE_PRIVATE).getString("deviceToken", null);
        if (deviceId == null || token == null) return;
        sendHeartbeat(deviceId, token);
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API + "/api/device/next?deviceId=" + deviceId).openConnection();
            c.setRequestMethod("GET"); c.setConnectTimeout(5000); c.setReadTimeout(5000);
            c.setRequestProperty("Authorization", "Bearer " + token);
            if (c.getResponseCode() != 200) return;
            JSONObject response = new JSONObject(new String(c.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            JSONArray commands = response.optJSONArray("commands");
            if (commands == null) return;
            for (int i = 0; i < commands.length(); i++) executeCommand(commands.getJSONObject(i), deviceId, token);
        } catch (Exception ignored) {
        } finally { if (c != null) c.disconnect(); }
    }

    private void sendHeartbeat(String deviceId, String token) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API + "/api/device/state").openConnection();
            c.setRequestMethod("POST"); c.setConnectTimeout(4000); c.setReadTimeout(4000);
            c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + token);
            JSONObject state = new JSONObject()
                .put("accessibilityEnabled", isAvailable())
                .put("controlEnabled", getSharedPreferences("remote", MODE_PRIVATE).getBoolean("controlEnabled", false))
                .put("screenSharing", ScreenCaptureService.isActive())
                .put("lastPollAt", System.currentTimeMillis());
            byte[] body = new JSONObject().put("deviceId", deviceId).put("state", state)
                .toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = c.getOutputStream()) { os.write(body); }
            c.getResponseCode();
        } catch (Exception ignored) {
        } finally { if (c != null) c.disconnect(); }
    }

    private void executeCommand(JSONObject command, String deviceId, String token) {
        String action = command.optString("action");
        String id = command.optString("id");
        boolean accepted = false;
        try {
            if ("tap".equals(action)) {
                accepted = gesture((float)command.getDouble("x"), (float)command.getDouble("y"),
                    (float)command.getDouble("x"), (float)command.getDouble("y"), 80, null);
            } else if ("swipe".equals(action)) {
                accepted = gesture((float)command.getDouble("x"), (float)command.getDouble("y"),
                    (float)command.getDouble("x2"), (float)command.getDouble("y2"), command.optLong("durationMs", 400), null);
            } else if ("back".equals(action)) {
                accepted = performGlobalAction(GLOBAL_ACTION_BACK);
            } else if ("home".equals(action)) {
                accepted = performGlobalAction(GLOBAL_ACTION_HOME);
            }
        } catch (Exception ignored) { }
        sendAck(deviceId, token, id, accepted ? "accepted" : "rejected");
    }

    private void sendAck(String deviceId, String token, String commandId, String result) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API + "/api/device/ack").openConnection();
            c.setRequestMethod("POST"); c.setConnectTimeout(5000); c.setReadTimeout(5000);
            c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + token);
            byte[] body = new JSONObject().put("deviceId", deviceId).put("commandId", commandId)
                .put("result", result).toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = c.getOutputStream()) { os.write(body); }
            c.getResponseCode();
        } catch (Exception ignored) {
        } finally { if (c != null) c.disconnect(); }
    }
}