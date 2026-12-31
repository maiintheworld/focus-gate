package org.family.focuslock;

import android.app.AlarmManager;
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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.family.focuslock.Rules.Mode;

/** Stores the agreement and applies it through Android's device owner APIs. */
final class Policy {
    private static final String TAG = "FocusLock";

    /** Never hidden: calls, emergency alerts and parts the phone needs to work. */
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

    /** Applied in every restricted mode. */
    private static final String[] BASE = {
            UserManager.DISALLOW_FACTORY_RESET, UserManager.DISALLOW_SAFE_BOOT,
            UserManager.DISALLOW_ADD_USER, UserManager.DISALLOW_CONFIG_DATE_TIME };
    /** Lifted during the update window. */
    private static final String[] INSTALL = {
            UserManager.DISALLOW_INSTALL_APPS, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
            UserManager.DISALLOW_UNINSTALL_APPS };

    private final Context c;
    private final DevicePolicyManager dpm;
    private final PackageManager pm;
    private final ComponentName admin;
    private final SharedPreferences prefs;

    Policy(Context context) {
        c = context.getApplicationContext();
        dpm = c.getSystemService(DevicePolicyManager.class);
        pm = c.getPackageManager();
        admin = new ComponentName(c, AdminReceiver.class);
        prefs = c.getSharedPreferences("state", Context.MODE_PRIVATE);
    }

    boolean isOwner() { return dpm.isDeviceOwnerApp(c.getPackageName()); }
    Mode mode() { return Mode.valueOf(prefs.getString("mode", Mode.OPEN.name())); }
    long until() { return prefs.getLong("until", 0); }
    long agreedAt() { return prefs.getLong("agreedAt", 0); }
    Set<String> allowed() { return new TreeSet<>(prefs.getStringSet("allowed", new HashSet<>())); }

    void startTrial(Set<String> allowed) {
        long now = System.currentTimeMillis();
        prefs.edit().putStringSet("allowed", allowed).putLong("agreedAt", now)
                .putString("mode", Mode.TRIAL.name()).putLong("until", now + Rules.TRIAL_MS).commit();
        apply();
    }

    void lock(Set<String> allowed, String pin) {
        prefs.edit().putStringSet("allowed", allowed).putString("pin", Rules.hashPin(pin))
                .putLong("agreedAt", System.currentTimeMillis()).putInt("fails", 0)
                .putLong("pinBlockedUntil", 0)
                .putString("mode", Mode.LOCKED.name()).putLong("until", 0).commit();
        apply();
    }

    void startUpdates() { set(Mode.UPDATING, System.currentTimeMillis() + Rules.UPDATE_MS); }
    void relock() { set(Mode.LOCKED, 0); }
    void open() { set(Mode.OPEN, 0); }

    long pinBlockedUntil() { return prefs.getLong("pinBlockedUntil", 0); }

    boolean tryPin(String pin) {
        long now = System.currentTimeMillis();
        if (now < pinBlockedUntil()) return false;
        boolean ok = Rules.checkPin(pin, prefs.getString("pin", ""));
        int fails = ok ? 0 : prefs.getInt("fails", 0) + 1;
        long wait = Rules.pinWait(fails);
        prefs.edit().putInt("fails", fails).putLong("pinBlockedUntil", wait == 0 ? 0 : now + wait).commit();
        return ok;
    }

    /** Ends a trial or update window when its timer is up, then makes sure the phone
     *  matches the saved mode. A full lock never ends on a timer: only the PIN ends it. */
    void tick() {
        if (!isOwner()) return;
        Mode next = Rules.next(mode(), until(), System.currentTimeMillis());
        if (next != mode()) set(next, 0); else apply();
    }

    /** Removes every restriction and gives up device ownership, so the app can be uninstalled.
     *  Reached only after the PIN is entered (or from the un-locked trial). */
    void end() {
        prefs.edit().putString("mode", Mode.OPEN.name()).putLong("until", 0).commit();
        apply();
        prefs.edit().clear().commit();
        schedule();
        dpm.clearDeviceOwnerApp(c.getPackageName());
    }

    private void set(Mode m, long until) {
        prefs.edit().putString("mode", m.name()).putLong("until", until).commit();
        apply();
    }

    private void apply() {
        schedule();
        if (!isOwner()) return;
        Mode m = mode();
        boolean closed = m == Mode.LOCKED || m == Mode.TRIAL;
        restrict(BASE, m != Mode.OPEN);
        restrict(INSTALL, closed);
        // USB debugging stays available in a trial, so a computer can still rescue the phone.
        restrict(new String[] { UserManager.DISALLOW_DEBUGGING_FEATURES },
                m == Mode.LOCKED || m == Mode.UPDATING);
        if (closed) hideOthers(); else unhideAll();
    }

    private void restrict(String[] keys, boolean on) {
        for (String k : keys) {
            if (on) dpm.addUserRestriction(admin, k); else dpm.clearUserRestriction(admin, k);
        }
    }

    private void hideOthers() {
        Set<String> hidden = new HashSet<>(prefs.getStringSet("hidden", new HashSet<>()));
        Set<String> targets = Rules.toHide(openableApps(), allowed(), essentialApps());
        hidden.addAll(targets);
        // Saved first: if hiding is interrupted, we still know what to bring back.
        prefs.edit().putStringSet("hidden", hidden).commit();
        for (String p : targets) setHidden(p, true);
    }

    private void unhideAll() {
        // Asks the system as well, in case the saved list is incomplete.
        Set<String> all = new HashSet<>(prefs.getStringSet("hidden", new HashSet<>()));
        for (PackageInfo i : pm.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)) {
            try {
                if (dpm.isApplicationHidden(admin, i.packageName)) all.add(i.packageName);
            } catch (RuntimeException e) {
                Log.w(TAG, "cannot check " + i.packageName, e);
            }
        }
        Set<String> left = new HashSet<>();
        for (String p : all) if (!setHidden(p, false)) left.add(p);
        prefs.edit().putStringSet("hidden", left).commit();
    }

    private boolean setHidden(String p, boolean hide) {
        try {
            dpm.setApplicationHidden(admin, p, hide);
            if (dpm.isApplicationHidden(admin, p) == hide) return true;
            Log.w(TAG, "could not change " + p);
        } catch (RuntimeException e) {
            Log.w(TAG, "could not change " + p, e);
        }
        // An app that is no longer installed has nothing to unhide.
        try {
            pm.getPackageInfo(p, PackageManager.MATCH_UNINSTALLED_PACKAGES);
            return false;
        } catch (PackageManager.NameNotFoundException e) {
            return true;
        }
    }

    /** Every app with an icon, plus every browser. */
    Set<String> openableApps() {
        Set<String> out = new TreeSet<>();
        add(out, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER));
        add(out, new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE));
        return out;
    }

    Set<String> essentialApps() {
        Set<String> out = new TreeSet<>(ALWAYS_KEEP);
        out.add(c.getPackageName());
        add(out, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
        add(out, new Intent(Settings.ACTION_SETTINGS));
        String dialer = c.getSystemService(TelecomManager.class).getDefaultDialerPackage();
        if (dialer != null) out.add(dialer);
        String sms = Telephony.Sms.getDefaultSmsPackage(c);
        if (sms != null) out.add(sms);
        PackageInfo web = WebView.getCurrentWebViewPackage();
        if (web != null) out.add(web.packageName);
        for (InputMethodInfo i : c.getSystemService(InputMethodManager.class).getEnabledInputMethodList()) {
            out.add(i.getPackageName());
        }
        return out;
    }

    private void add(Set<String> out, Intent i) {
        for (ResolveInfo r : pm.queryIntentActivities(i, PackageManager.MATCH_ALL)) {
            out.add(r.activityInfo.packageName);
        }
    }

    private void schedule() {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, TickReceiver.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        long at = Rules.wakeAt(mode(), until());
        if (at > 0) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }
}
