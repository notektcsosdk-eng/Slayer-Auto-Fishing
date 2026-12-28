package com.athit.remotecontroller;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String API = "https://remote-controller-relay-api-production.up.railway.app";
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private TextView serviceStatus, testStatus, pairingStatus;
    private Button testButton;
    private EditText pairingCode;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean testFinished = false;

    @Override protected void onCreate(Bundle state) { super.onCreate(state); buildScreen(); }
    @Override protected void onResume() { super.onResume(); refreshServiceStatus(); }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 30, 28, 24);
        root.setGravity(Gravity.TOP);

        TextView title = new TextView(this);
        title.setText("รีโมทคอนโทรล"); title.setTextSize(25); root.addView(title);

        TextView intro = new TextView(this);
        intro.setText("\nเชื่อมต่อมือถือกับ Relay Server ผ่านรหัสจับคู่\nคำสั่งระยะไกลจะทำงานเมื่อเปิด Accessibility Service และจับคู่สำเร็จเท่านั้น");
        intro.setTextSize(16); root.addView(intro);

        Button accessibility = new Button(this);
        accessibility.setText("เปิดหน้าการช่วยเหลือพิเศษ");
        accessibility.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(accessibility);

        serviceStatus = new TextView(this);
        serviceStatus.setTextSize(15); serviceStatus.setPadding(0, 12, 0, 8); root.addView(serviceStatus);

        pairingCode = new EditText(this);
        pairingCode.setSingleLine(true); pairingCode.setInputType(2);
        pairingCode.setHint("กรอกรหัส PIN 6 หลัก"); root.addView(pairingCode);

        Button pairButton = new Button(this);
        pairButton.setText("จับคู่กับ Relay Server");
        pairButton.setOnClickListener(v -> pairDevice()); root.addView(pairButton);

        pairingStatus = new TextView(this);
        pairingStatus.setTextSize(14); pairingStatus.setPadding(0, 8, 0, 8); root.addView(pairingStatus);

        testButton = new Button(this);
        testButton.setText("ทดสอบแตะตรงกลางหน้าจอ");
        testButton.setOnClickListener(v -> runTapTest()); root.addView(testButton);

        testStatus = new TextView(this);
        testStatus.setText("สถานะการทดสอบ: ยังไม่ได้ทดสอบ");
        testStatus.setTextSize(15); testStatus.setPadding(0, 8, 0, 8); root.addView(testStatus);

        TextView safety = new TextView(this);
        safety.setText("\nความปลอดภัย: ใช้ PIN ส่วนตัวเพื่อจับคู่ เก็บโทเคนไว้ในพื้นที่ส่วนตัวของแอป และปิดสิทธิ์ได้จากการตั้งค่า Android");
        safety.setTextSize(14); root.addView(safety);
        setContentView(root);
    }

    private void pairDevice() {
        String code = pairingCode.getText().toString().trim();
        if (code.length() != 6) { pairingStatus.setText("กรุณากรอกรหัส 6 หลัก"); return; }
        pairingStatus.setText("กำลังจับคู่...");
        network.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(API + "/api/device/pair-with-pin").openConnection();
                c.setRequestMethod("POST"); c.setConnectTimeout(10000); c.setReadTimeout(10000);
                c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
                byte[] body = new JSONObject().put("pin", code).toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = c.getOutputStream()) { os.write(body); }
                int status = c.getResponseCode();
                java.io.InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream();
                byte[] data = in.readAllBytes();
                JSONObject result = new JSONObject(new String(data, StandardCharsets.UTF_8));
                if (status >= 200 && status < 300) {
                    getSharedPreferences("remote", MODE_PRIVATE).edit()
                        .putString("deviceId", result.getString("deviceId"))
                        .putString("deviceToken", result.getString("deviceToken")).apply();
                    runOnUiThread(() -> pairingStatus.setText("จับคู่สำเร็จ รหัสอุปกรณ์: " + result.optString("deviceId")));
                } else {
                    runOnUiThread(() -> pairingStatus.setText("จับคู่ไม่สำเร็จ: PIN ไม่ถูกต้อง หรือเซิร์ฟเวอร์ยังไม่พร้อม"));
                }
            } catch (Exception ex) {
                runOnUiThread(() -> pairingStatus.setText("เชื่อมต่อไม่ได้: " + ex.getClass().getSimpleName()));
            } finally { if (c != null) c.disconnect(); }
        });
    }

    private void refreshServiceStatus() {
        boolean ready = RemoteAccessibilityService.isAvailable();
        if (serviceStatus != null) serviceStatus.setText(ready
            ? "สถานะ Accessibility: พร้อมใช้งาน"
            : "สถานะ Accessibility: ยังไม่เปิดบริการ กรุณาตรวจสอบการตั้งค่า");
        if (testButton != null) testButton.setEnabled(ready);
    }

    private void runTapTest() {
        if (!RemoteAccessibilityService.isAvailable()) { refreshServiceStatus(); Toast.makeText(this, "ยังไม่พบ Accessibility Service", Toast.LENGTH_LONG).show(); return; }
        DisplayMetrics metrics = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        float x = metrics.widthPixels / 2f, y = metrics.heightPixels / 2f;
        testFinished = false;
        testButton.setEnabled(false); testStatus.setText("กำลังส่งคำสั่งแตะ...");
        boolean accepted = RemoteAccessibilityService.tap(x, y, new android.accessibilityservice.AccessibilityService.GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription gesture) {
                runOnUiThread(() -> { if (testFinished) return; testFinished = true; testStatus.setText("สถานะการทดสอบ: Android ทำท่าทางแตะเสร็จแล้ว"); testButton.setEnabled(true); });
            }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription gesture) {
                runOnUiThread(() -> { if (testFinished) return; testFinished = true; testStatus.setText("สถานะการทดสอบ: Android ยกเลิกท่าทางแตะ"); testButton.setEnabled(true); });
            }
        });
        if (!accepted) { testFinished = true; testStatus.setText("สถานะการทดสอบ: Accessibility ไม่รับคำสั่งแตะ"); testButton.setEnabled(true); return; }
        testStatus.setText("ส่งคำสั่งแล้ว กำลังรอผลจาก Android...");
        mainHandler.postDelayed(() -> {
            if (!testFinished) {
                testFinished = true;
                testStatus.setText("ไม่พบผลตอบกลับจาก Android ภายใน 5 วินาที กรุณาตรวจสอบบริการ Accessibility");
                testButton.setEnabled(true);
            }
        }, 5000);
    }
}