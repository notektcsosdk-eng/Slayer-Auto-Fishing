package com.athit.remotecontroller;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.view.accessibility.AccessibilityEvent;

/**
 * Local gesture executor only. No network listener is implemented in this bootstrap.
 * Gestures must only be dispatched after a future authenticated, user-approved command.
 */
public final class RemoteAccessibilityService extends AccessibilityService {
    private static RemoteAccessibilityService instance;

    @Override public void onServiceConnected() { instance = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) { /* no screen content collection */ }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    public static boolean isAvailable() { return instance != null; }

    public static boolean tap(float x, float y) {
        if (instance == null || x < 0 || y < 0) return false;
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, 80))
            .build();
        return instance.dispatchGesture(gesture, null, null);
    }
}
