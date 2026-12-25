package com.megent.app;

import android.app.Notification;
import android.content.Context;
import android.content.pm.PackageManager;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Lets Megent know which apps have notifications waiting. It reads only the app names, nothing is stored or sent. */
public class MegentNotifService extends NotificationListenerService {
    static volatile MegentNotifService instance;

    @Override public void onListenerConnected() { instance = this; }
    @Override public void onListenerDisconnected() { instance = null; }

    private static String labelOf(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        try { return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); }
        catch (Exception e) { return pkg.substring(pkg.lastIndexOf('.') + 1); }
    }

    /**
     * "open whatsapp" or "open it": if that app has a notification waiting, open the notification itself
     * (the exact chat or mail). Returns false when no waiting notification matches, so normal app opening can run.
     */
    static boolean openFor(Context c, String spoken) {
        MegentNotifService s = instance;
        if (s == null) return false;
        StatusBarNotification[] all;
        try { all = s.getActiveNotifications(); } catch (Exception e) { return false; }
        if (all == null) return false;
        String want = spoken.toLowerCase(java.util.Locale.US).replaceAll("\\b(the|my|app|application|please|notification|notifications)\\b", "").replaceAll("[^a-z0-9 ]", "").trim();
        boolean any = want.isEmpty() || want.matches("it|that|this|that one|this one");
        StatusBarNotification best = null;
        for (StatusBarNotification n : all) {
            if (!n.isClearable() || n.getPackageName().equals(c.getPackageName())) continue;
            if ((n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            String label = labelOf(c, n.getPackageName()).toLowerCase(java.util.Locale.US);
            boolean match = any || label.contains(want) || want.contains(label);
            if (match && (best == null || n.getPostTime() > best.getPostTime())) best = n;
        }
        if (best == null) return false;
        try {
            if (best.getNotification().contentIntent != null) { best.getNotification().contentIntent.send(); return true; }
        } catch (Exception ignored) { }
        try {
            android.content.Intent i = c.getPackageManager().getLaunchIntentForPackage(best.getPackageName());
            if (i == null) return false;
            c.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) { return false; }
    }

    /** The spoken answer, or null when Notification access has not been allowed yet. */
    static String answer(Context c) {
        MegentNotifService s = instance;
        if (s == null) return null;
        StatusBarNotification[] all;
        try { all = s.getActiveNotifications(); } catch (Exception e) { return null; }
        PackageManager pm = c.getPackageManager();
        LinkedHashSet<String> apps = new LinkedHashSet<>();
        if (all != null) for (StatusBarNotification n : all) {
            if (!n.isClearable() || n.getPackageName().equals(c.getPackageName())) continue;
            if ((n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            String name;
            try { name = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(n.getPackageName(), 0))); }
            catch (Exception e) {
                String p = n.getPackageName();
                name = p.substring(p.lastIndexOf('.') + 1);
            }
            apps.add(name);
        }
        if (apps.isEmpty()) return "No, you don't have any notifications.";
        List<String> l = new ArrayList<>(apps);
        String list = l.size() == 1 ? l.get(0)
            : String.join(", ", l.subList(0, l.size() - 1)) + " and " + l.get(l.size() - 1);
        return "Yes, you have a notification from " + list + ".";
    }
}
