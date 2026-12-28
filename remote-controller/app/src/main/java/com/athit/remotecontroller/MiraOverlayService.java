package com.athit.remotecontroller;

import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/** User-controlled floating MIRA companion. It does not capture or transmit screen contents. */
public final class MiraOverlayService extends Service {
    private WindowManager windowManager;
    private View bubble;
    private WindowManager.LayoutParams params;
    private float downRawX, downRawY;
    private int startX, startY;
    private boolean moved;

    @Override public void onCreate() {
        super.onCreate();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        FrameLayout root = new FrameLayout(this);
        root.setClipChildren(false);
        AiAvatarView avatar = new AiAvatarView(this);
        root.addView(avatar, new FrameLayout.LayoutParams(150, 150, Gravity.CENTER));
        TextView hint = new TextView(this);
        hint.setText("MIRA");
        hint.setTextColor(0xffffffff);
        hint.setTextSize(10);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(150, 24, Gravity.BOTTOM);
        root.addView(hint, hp);
        bubble = root;
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        params = new WindowManager.LayoutParams(160, 178, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 12;
        params.y = 180;
        root.setOnTouchListener(this::onTouchBubble);
        windowManager.addView(root, params);
    }

    private boolean onTouchBubble(View view, MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = event.getRawX(); downRawY = event.getRawY();
                startX = params.x; startY = params.y; moved = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downRawX, dy = event.getRawY() - downRawY;
                if (Math.abs(dx) > 8 || Math.abs(dy) > 8) moved = true;
                params.x = startX + (int) dx; params.y = startY + (int) dy;
                if (bubble != null && bubble.isAttachedToWindow()) windowManager.updateViewLayout(bubble, params);
                return true;
            case MotionEvent.ACTION_UP:
                if (!moved) {
                    Intent open = new Intent(this, MainActivity.class);
                    open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(open);
                }
                return true;
        }
        return true;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override public void onDestroy() {
        if (windowManager != null && bubble != null && bubble.isAttachedToWindow()) {
            windowManager.removeView(bubble);
        }
        bubble = null;
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
