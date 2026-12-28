package com.athit.remotecontroller;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class MainActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 36, 28, 28);
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView title = new TextView(this);
        title.setText("Remote Controller");
        title.setTextSize(25);
        root.addView(title);

        TextView status = new TextView(this);
        status.setText("\nขั้นเตรียมแอปควบคุมมือถือ\n\nตอนนี้ยังไม่มีการเชื่อมต่ออินเทอร์เน็ตหรือคำสั่งจาก AI\nแอปจะไม่รับคำสั่งจากภายนอกจนกว่าจะตั้งค่าระบบเชื่อมต่อที่ปลอดภัย");
        status.setTextSize(16);
        root.addView(status);

        Button accessibility = new Button(this);
        accessibility.setText("เปิดหน้าการช่วยเหลือพิเศษ");
        accessibility.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(accessibility);

        TextView note = new TextView(this);
        note.setText("\nความปลอดภัย: เปิดสิทธิ์นี้เฉพาะเมื่อคุณต้องการทดสอบ และปิดได้จากการตั้งค่า Android");
        note.setTextSize(14);
        root.addView(note);

        setContentView(root);
    }
}
