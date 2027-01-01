package org.family.focusgate;

import android.app.AlarmManager;
import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.os.Process;
import android.app.PendingIntent;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.UserManager;
import android.provider.Settings;
import android.provider.Telephony;
import android.telecom.TelecomManager;
import android.util.Log;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Stores the agreement and applies it through Android's device-owner APIs.
 * Blocked apps are suspended (they stay installed and visible, but show a
 * "paused" dialog when tapped) rather than hidden.
 */
final class Controller {
    private static final String TAG = "FocusGate";

    /** Never blocked: calls, emergency alerts and parts the phone needs to work. */
    private static final List<String> ALWAYS_KEEP = Arrays.asList(
            "android", "com.android.systemui", "com.android.settings", "com.android.phone",
            "com.android.server.telecom", "com.android.stk", "com.android.emergency",
            "com.android.cellbroadcastreceiver", "com.google.android.cellbroadcastreceiver",
            "com.google.android.apps.safetyhub", "com.sec.android.app.safetyassurance",
            "com.samsung.android.incallui", "com.samsung.android.dialer",
            "com.android.contacts", "com.google.android.contacts", "com.samsung.android.app.contacts",
            "com.google.android.gms", "com.google.android.gsf",
            "com.android.documentsui", "com.google.android.documentsui",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller");

    /**
     * Apps that look system-ish but are fine to block, so the parent can choose to
     * lock them: the Google search/Assistant app and the SIM Toolkit. Removed from
     * the essential set so they appear as normal, uncheckable-by-default entries.
     */
    private static final List<String> NEVER_ESSENTIAL = Arrays.asList(
            "com.google.android.googlequicksearchbox",
            "com.android.stk", "com.android.stk2");

    /** Always on while the gate is on. */
    private static final String[] BASE = {
            UserManager.DISALLOW_FACTORY_RESET, UserManager.DISALLOW_SAFE_BOOT,
            UserManager.DISALLOW_ADD_USER, UserManager.DISALLOW_INSTALL_APPS,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, UserManager.DISALLOW_UNINSTALL_APPS,
            UserManager.DISALLOW_DEBUGGING_FEATURES };

    private final Context c;
    private final DevicePolicyManager dpm;
    private final PackageManager pm;
    private final ComponentName admin;
    private final SharedPreferences prefs;

    Controller(Context context) {
        c = context.getApplicationContext();
        dpm = c.getSystemService(DevicePolicyManager.class);
        pm = c.getPackageManager();
        admin = new ComponentName(c, AdminReceiver.class);
        prefs = c.getSharedPreferences("state", Context.MODE_PRIVATE);
    }

    boolean isOwner() { return dpm.isDeviceOwnerApp(c.getPackageName()); }
    boolean isOn() { return prefs.getBoolean("on", false) && isOwner(); }
    boolean hasPin() { return prefs.contains("pin"); }
    long agreedAt() { return prefs.getLong("agreedAt", 0); }
    long openAllUntil() { return prefs.getLong("openAll", 0); }

    Set<String> allowed() { return new TreeSet<>(prefs.getStringSet("allowed", new HashSet<>())); }

    /** Package -> expiry time for temporary passes that have not yet expired. */
    Map<String, Long> passes() {
        Map<String, Long> m = new TreeMap<>();
        long now = System.currentTimeMillis();
        for (String s : prefs.getStringSet("passes", new HashSet<>())) {
            int i = s.lastIndexOf('|');
            if (i > 0) {
                long exp = Long.parseLong(s.substring(i + 1));
                if (exp > now) m.put(s.substring(0, i), exp);
            }
        }
        return m;
    }

    private void savePasses(Map<String, Long> m) {
        Set<String> out = new HashSet<>();
        for (Map.Entry<String, Long> e : m.entrySet()) out.add(e.getKey() + "|" + e.getValue());
        prefs.edit().putStringSet("passes", out).commit();
    }

    // ---- parent actions (the UI gates these behind the PIN) ----

    void turnOn(Set<String> allowed, String pin) {
        prefs.edit().putStringSet("allowed", allowed).putString("pin", Gate.hashPin(pin))
                .putLong("agreedAt", System.currentTimeMillis()).putInt("fails", 0)
                .putLong("pinBlockedUntil", 0).putBoolean("on", true)
                .remove("passes").remove("openAll").commit();
        apply();
    }

    void setAllowed(Set<String> allowed) {
        prefs.edit().putStringSet("allowed", allowed).commit();
        apply();
    }

    void grantPass(String pkg, int minutes) {
        Map<String, Long> m = passes();
        m.put(pkg, System.currentTimeMillis() + (long) minutes * Gate.MINUTE);
        savePasses(m);
        apply();
    }

    void openEverythingForUpdates() {
        prefs.edit().putLong("openAll", System.currentTimeMillis() + Gate.UPDATE_MS).commit();
        apply();
    }

    void endUpdates() { prefs.edit().putLong("openAll", 0).commit(); apply(); }

    /** Set the open-everything window to an exact time (used by remote commands). */
    void setOpenAllUntil(long until) { prefs.edit().putLong("openAll", until).commit(); apply(); }

    /** Foreground seconds per package since a moment, for the remote usage report. */
    Map<String, Long> usageByPackage(long start) {
        Map<String, Long> out = new TreeMap<>();
        UsageStatsManager u = c.getSystemService(UsageStatsManager.class);
        if (u == null) return out;
        Map<String, UsageStats> m = u.queryAndAggregateUsageStats(start, System.currentTimeMillis());
        for (UsageStats st : m.values()) {
            long sec = st.getTotalTimeInForeground() / 1000;
            if (sec > 0 && !st.getPackageName().equals(c.getPackageName())) {
                out.put(st.getPackageName(), sec);
            }
        }
        return out;
    }

    /** Lifts every block and gives up device ownership, so the app can be uninstalled. */
    void turnOff() {
        prefs.edit().putBoolean("on", false).putLong("openAll", 0).remove("passes").commit();
        apply();
        prefs.edit().clear().commit();
        schedule();
        dpm.clearDeviceOwnerApp(c.getPackageName());
    }

    long pinBlockedUntil() { return prefs.getLong("pinBlockedUntil", 0); }

    boolean tryPin(String pin) {
        long now = System.currentTimeMillis();
        if (now < pinBlockedUntil()) return false;
        boolean ok = Gate.checkPin(pin, prefs.getString("pin", null));
        int fails = ok ? 0 : prefs.getInt("fails", 0) + 1;
        long wait = Gate.pinWait(fails);
        prefs.edit().putInt("fails", fails).putLong("pinBlockedUntil", wait == 0 ? 0 : now + wait).commit();
        return ok;
    }

    // ---- enforcement ----

    /** Makes the phone match the saved state, then reports to the cloud if it is set up. */
    void apply() {
        applyLocal();
        CloudSync.get(c).onStateChanged();
    }

    private void applyLocal() {
        if (!isOwner()) return;
        long now = System.currentTimeMillis();
        Map<String, Long> p = passes();
        Gate.dropExpired(p, now);
        savePasses(p);
        schedule();

        if (!isOn()) { for (String k : BASE) dpm.clearUserRestriction(admin, k); unblockAll(); return; }
        // During the PIN-opened 30-minute update window, allow installing apps so the
        // parent can sideload an app update (e.g. to add remote monitoring) without a
        // computer; device ownership is kept. Everything else stays locked.
        boolean updateWindow = now < openAllUntil();
        for (String k : BASE) {
            if (updateWindow && (k.equals(UserManager.DISALLOW_INSTALL_APPS)
                    || k.equals(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES))) {
                dpm.clearUserRestriction(admin, k);
            } else {
                dpm.addUserRestriction(admin, k);
            }
        }

        Set<String> block = Gate.blockedNow(openableApps(), essentialApps(), allowed(), p,
                openAllUntil(), now);
        Set<String> wasBlocked = new HashSet<>(prefs.getStringSet("blocked", new HashSet<>()));
        // Record first, so an interrupted run still knows what to release later.
        Set<String> record = new HashSet<>(wasBlocked);
        record.addAll(block);
        prefs.edit().putStringSet("blocked", record).commit();

        suspend(new ArrayList<>(block), true);
        Set<String> release = new HashSet<>(wasBlocked);
        release.removeAll(block);
        suspend(new ArrayList<>(release), false);
        prefs.edit().putStringSet("blocked", block).commit();
    }

    private void unblockAll() {
        Set<String> all = new HashSet<>(prefs.getStringSet("blocked", new HashSet<>()));
        for (PackageInfo i : pm.getInstalledPackages(0)) {
            try {
                if (pm.isPackageSuspended(i.packageName)) all.add(i.packageName);
            } catch (PackageManager.NameNotFoundException | IllegalArgumentException
                    | SecurityException e) {
                Log.w(TAG, "cannot check " + i.packageName, e);
            }
        }
        suspend(new ArrayList<>(all), false);
        // Also un-hide anything we had to hide (apps that cannot be suspended, e.g. Play Store).
        Set<String> hidden = new HashSet<>(prefs.getStringSet("hidden", new HashSet<>()));
        for (String pkg : hidden) {
            try { dpm.setApplicationHidden(admin, pkg, false); }
            catch (RuntimeException e) { Log.w(TAG, "unhide failed " + pkg, e); }
        }
        prefs.edit().remove("blocked").remove("hidden").commit();
    }

    /**
     * Blocks (on=true) or releases (on=false) the given apps. Preferred way is to
     * suspend them (they stay visible, show a "paused" dialog). Some core system apps
     * — notably the Play Store — cannot be suspended; for those we fall back to hiding
     * the app so it is genuinely blocked. Hidden apps are tracked so they get un-hidden.
     */
    private void suspend(List<String> pkgs, boolean on) {
        if (pkgs.isEmpty()) return;
        String[] failed;
        try {
            failed = dpm.setPackagesSuspended(admin, pkgs.toArray(new String[0]), on);
        } catch (RuntimeException e) {
            Log.w(TAG, "suspend call failed", e);
            failed = pkgs.toArray(new String[0]);
        }
        if (failed == null || failed.length == 0) return;
        Log.w(TAG, "cannot suspend, hiding instead: " + Arrays.toString(failed));
        Set<String> hidden = new HashSet<>(prefs.getStringSet("hidden", new HashSet<>()));
        for (String pkg : failed) {
            try {
                dpm.setApplicationHidden(admin, pkg, on);
                if (on) hidden.add(pkg); else hidden.remove(pkg);
            } catch (RuntimeException e) {
                Log.w(TAG, "hide fallback failed " + pkg, e);
            }
        }
        prefs.edit().putStringSet("hidden", hidden).commit();
    }

    // ---- the app lists ----

    /** Every app the person can launch: anything with a launcher icon, plus browsers. */
    Set<String> openableApps() {
        Set<String> out = new TreeSet<>();
        add(out, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER));
        add(out, new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE));
        out.remove(c.getPackageName());
        return out;
    }

    Set<String> essentialApps() {
        Set<String> out = new TreeSet<>(ALWAYS_KEEP);
        out.add(c.getPackageName());
        add(out, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
        add(out, new Intent(Settings.ACTION_SETTINGS));
        TelecomManager tm = c.getSystemService(TelecomManager.class);
        if (tm != null && tm.getDefaultDialerPackage() != null) out.add(tm.getDefaultDialerPackage());
        String sms = Telephony.Sms.getDefaultSmsPackage(c);
        if (sms != null) out.add(sms);
        PackageInfo web = WebView.getCurrentWebViewPackage();
        if (web != null) out.add(web.packageName);
        InputMethodManager im = c.getSystemService(InputMethodManager.class);
        if (im != null) for (InputMethodInfo i : im.getEnabledInputMethodList()) out.add(i.getPackageName());
        out.removeAll(NEVER_ESSENTIAL);
        return out;
    }

    private void add(Set<String> out, Intent i) {
        for (ResolveInfo r : pm.queryIntentActivities(i, PackageManager.MATCH_ALL)) {
            out.add(r.activityInfo.packageName);
        }
    }

    // ---- usage reporting (parent only; the UI keeps it behind the PIN) ----

    /** True once the phone's "Usage access" has been granted to this app. */
    boolean hasUsageAccess() {
        AppOpsManager ao = c.getSystemService(AppOpsManager.class);
        if (ao == null) return false;
        int mode = ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(), c.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    /** Foreground time per app since the given moment, longest first, excluding this app. */
    List<String[]> usageSince(long start) {
        UsageStatsManager u = c.getSystemService(UsageStatsManager.class);
        List<String[]> out = new ArrayList<>();
        if (u == null) return out;
        Map<String, UsageStats> m = u.queryAndAggregateUsageStats(start, System.currentTimeMillis());
        List<UsageStats> list = new ArrayList<>(m.values());
        list.sort((a, b) -> Long.compare(b.getTotalTimeInForeground(), a.getTotalTimeInForeground()));
        for (UsageStats st : list) {
            long t = st.getTotalTimeInForeground();
            if (t <= 0 || st.getPackageName().equals(c.getPackageName())) continue;
            out.add(new String[] { label(st.getPackageName()).toString(), Long.toString(t) });
        }
        return out;
    }

    CharSequence label(String p) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(p, 0));
        } catch (PackageManager.NameNotFoundException e) {
            return p;
        }
    }

    private void schedule() {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, TickReceiver.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        long now = System.currentTimeMillis();
        long at = Gate.nextWake(passes(), openAllUntil(), now);
        // Always wake at least once an hour so the cloud keeps a fresh "last seen"
        // timestamp; if it goes stale, the dashboard can warn the device is offline/wiped.
        long heartbeat = now + Gate.HEARTBEAT_MS;
        long when = (at <= 0) ? heartbeat : Math.min(at, heartbeat);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
    }
}
