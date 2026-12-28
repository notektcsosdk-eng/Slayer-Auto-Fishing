package com.athit.remotecontroller;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private final Handler handler = new Handler();
    private TextView serviceStatus;
    private TextView testStatus;
    private Button testButton;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildScreen();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshServiceStatus();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 30, 28, 24);
        root.setGravity(Gravity.TOP);

        TextView title = new TextView(this);
        title.setText("รีโมทคอนโทรล");
        title.setTextSize(25);
        root.addView(title);

        TextView intro = new TextView(this);
        intro.setText("\nขั้นเตรียมแอปควบคุมมือถือ\n\nขณะนี้ยังไม่มีการเชื่อมต่ออินเทอร์เน็ตหรือคำสั่งจาก AI แอปจะไม่รับคำสั่งจากภายนอกจนกว่าจะตั้งค่าการเชื่อมต่อที่ปลอดภัย");
        intro.setTextSize(16);
        root.addView(intro);

        Button accessibility = new Button(this);
        accessibility.setText("เปิดหน้าการช่วยเหลือพิเศษ");
        accessibility.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(accessibility);

        serviceStatus = new TextView(this);
        serviceStatus.setTextSize(15);
        serviceStatus.setPadding(0, 12, 0, 8);
        root.addView(serviceStatus);

        testButton = new Button(this);
        testButton.setText("ทดสอบแตะตรงกลางหน้าจอ");
        testButton.setOnClickListener(v -> runTapTest());
        root.addView(testButton);

        testStatus = new TextView(this);
        testStatus.setText("สถานะการทดสอบ: ยังไม่ได้ทดสอบ");
        testStatus.setTextSize(15);
        testStatus.setPadding(0, 8, 0, 8);
        root.addView(testStatus);

        TextView safety = new TextView(this);
        safety.setText("\nความปลอดภัย: การทดสอบจะส่งการแตะหนึ่งครั้งตรงกลางหน้าจอเท่านั้น ปิดสิทธิ์ได้จากการตั้งค่า Android");
        safety.setTextSize(14);
        root.addView(safety);

        setContentView(root);
    }

    private void refreshServiceStatus() {
        boolean ready = RemoteAccessibilityService.isAvailable();
        if (serviceStatus != null) {
            serviceStatus.setText(ready
                ? "สถานะ Accessibility: พร้อมใช้งาน"
                : "สถานะ Accessibility: ยังไม่เชื่อมต่อบริการ กรุณาตรวจสอบการตั้งค่า");
        }
        if (testButton != null) testButton.setEnabled(ready);
    }

    private void runTapTest() {
        if (!RemoteAccessibilityService.isAvailable()) {
            refreshServiceStatus();
            Toast.makeText(this, "ยังไม่พบ Accessibility Service", Toast.LENGTH_LONG).show();
            return;
        }

        DisplayMetrics metrics = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        float x = metrics.widthPixels / 2f;
        float y = metrics.heightPixels / 2f;

        testButton.setEnabled(false);
        testStatus.setText("สถานะการทดสอบ: กำลังส่งคำสั่งแตะหนึ่งครั้ง...");
        handler.postDelayed(() -> {
            boolean accepted = RemoteAccessibilityService.tap(x, y,
                new android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                    @Override public void onCompleted(android.accessibilityservice.GestureDescription gesture) {
                        runOnUiThread(() -> {
                            testStatus.setText("สถานะการทดสอบ: สำเร็จ ระบบส่งการแตะแล้ว");
                            testButton.setEnabled(true);
                        });
                    }

                    @Override public void onCancelled(android.accessibilityservice.GestureDescription gesture) {
                        runOnUiThread(() -> {
                            testStatus.setText("สถานะการทดสอบ: ถูกยกเลิกโดย Android");
                            testButton.setEnabled(true);
                        });
                    }
                });
            if (!accepted) {
                testStatus.setText("สถานะการทดสอบ: ส่งคำสั่งไม่สำเร็จ");
                testButton.setEnabled(true);
            }
        }, 350);
    }
}
