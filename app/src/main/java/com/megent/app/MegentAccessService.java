package com.megent.app;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.function.Consumer;

/** Lets Megent read the text on your screen and take a screenshot, only when you tap "Ask from screen". */
public class MegentAccessService extends AccessibilityService {
    static volatile MegentAccessService instance;

    @Override protected void onServiceConnected() { super.onServiceConnected(); instance = this; }
    @Override public boolean onUnbind(android.content.Intent i) { instance = null; return super.onUnbind(i); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    String screenText() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return "";
            StringBuilder sb = new StringBuilder();
            walk(root, sb, 0);
            return sb.toString().trim();
        } catch (Exception e) { return ""; }
    }

    private void walk(AccessibilityNodeInfo n, StringBuilder sb, int depth) {
        if (n == null || sb.length() > 6000 || depth > 40) return;
        if (!getPackageName().contentEquals(String.valueOf(n.getPackageName()))) {
            CharSequence t = n.getText();
            if (t != null && t.length() > 0) sb.append(t).append('\n');
            else if (n.getContentDescription() != null && n.getContentDescription().length() > 0) sb.append(n.getContentDescription()).append('\n');
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), sb, depth + 1);
    }

    /** Gives the callback a picture of the screen, or null when this phone's Android can't take one (Android 11 or newer needed). */
    void shot(Consumer<Bitmap> done) {
        if (Build.VERSION.SDK_INT < 30) { done.accept(null); return; }
        try {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult r) {
                    Bitmap copy = null;
                    try {
                        HardwareBuffer hb = r.getHardwareBuffer();
                        Bitmap b = Bitmap.wrapHardwareBuffer(hb, r.getColorSpace());
                        if (b != null) copy = b.copy(Bitmap.Config.ARGB_8888, false);
                        hb.close();
                    } catch (Exception ignored) { }
                    done.accept(copy);
                }
                @Override public void onFailure(int code) { done.accept(null); }
            });
        } catch (Exception e) { done.accept(null); }
    }
}
