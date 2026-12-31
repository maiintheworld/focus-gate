package org.family.focusgate;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.SetOptions;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Random;
import java.util.TreeSet;

/**
 * Optional cloud link (Firebase). Lets the parent watch status/usage and approve
 * "open app" requests from the web dashboard. Entirely additive: with no
 * firebase.properties bundled, this stays disabled and the gate works offline.
 * The device signs in anonymously; Firestore rules stop it from self-approving.
 */
final class CloudSync {
    private static final String TAG = "FocusGate/Cloud";
    private static CloudSync instance;

    static synchronized CloudSync get(Context c) {
        if (instance == null) instance = new CloudSync(c.getApplicationContext());
        return instance;
    }

    private final Context c;
    private final Controller ctl;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final boolean enabled;
    private String apiKey, appId, projectId, fid;

    private FirebaseFirestore db;
    private String uid, did;
    private boolean started, attached;

    private CloudSync(Context ctx) {
        c = ctx;
        ctl = new Controller(ctx);
        prefs = ctx.getSharedPreferences("cloud", Context.MODE_PRIVATE);
        Properties p = new Properties();
        boolean ok = false;
        try (InputStream in = ctx.getAssets().open("firebase.properties")) {
            p.load(in);
            apiKey = p.getProperty("apiKey");
            appId = p.getProperty("applicationId");
            projectId = p.getProperty("projectId");
            fid = p.getProperty("familyId", "family-1");
            ok = notBlank(apiKey) && notBlank(appId) && notBlank(projectId);
        } catch (Exception e) {
            Log.i(TAG, "no firebase.properties; cloud disabled");
        }
        enabled = ok;
    }

    boolean isEnabled() { return enabled; }
    private boolean ready() { return db != null && uid != null && did != null; }

    /** Starts (or resumes) the link. Safe to call repeatedly. */
    void start() {
        if (!enabled || started) { if (ready()) { pushReported(); pushUsage(); } return; }
        started = true;
        try {
            FirebaseOptions opts = new FirebaseOptions.Builder()
                    .setApiKey(apiKey).setApplicationId(appId).setProjectId(projectId).build();
            FirebaseApp app;
            try { app = FirebaseApp.getInstance("fg"); }
            catch (IllegalStateException e) { app = FirebaseApp.initializeApp(c, opts, "fg"); }
            db = FirebaseFirestore.getInstance(app);
            FirebaseAuth.getInstance(app).signInAnonymously()
                    .addOnSuccessListener(r -> {
                        uid = r.getUser() != null ? r.getUser().getUid() : null;
                        did = prefs.getString("did", null);
                        if (did != null) attach();
                        pushReported();
                        pushUsage();
                    })
                    .addOnFailureListener(e -> { started = false; Log.w(TAG, "sign-in failed", e); });
        } catch (RuntimeException e) {
            started = false;
            Log.w(TAG, "cloud start failed", e);
        }
    }

    /** Pushes current status to the cloud (called from Controller.apply). */
    void onStateChanged() { if (ready()) pushReported(); }

    // ---- pairing ----

    /** Writes a 6-digit pairing code and waits for the parent to pair; returns the code. */
    String showPairingCode() {
        if (!enabled || uid == null) return null;
        String code = String.format(Locale.US, "%06d", new Random().nextInt(1_000_000));
        Map<String, Object> m = new HashMap<>();
        m.put("deviceUid", uid);
        m.put("createdAt", FieldValue.serverTimestamp());
        family().collection("pairing").document(code).set(m);
        pollForPair("dev-" + code, 60);
        return code;
    }

    private void pollForPair(String candidate, int triesLeft) {
        if (triesLeft <= 0 || did != null) return;
        devRef(candidate).get()
                .addOnSuccessListener(snap -> {
                    if (snap.exists() && uid.equals(snap.getString("deviceUid"))) {
                        did = candidate;
                        prefs.edit().putString("did", did).apply();
                        attach();
                        pushReported();
                        pushUsage();
                    } else {
                        main.postDelayed(() -> pollForPair(candidate, triesLeft - 1), 5000);
                    }
                })
                .addOnFailureListener(e ->
                        main.postDelayed(() -> pollForPair(candidate, triesLeft - 1), 5000));
    }

    // ---- listeners (commands from the parent) ----

    private void attach() {
        if (attached || !ready()) return;
        attached = true;
        // Approved requests -> grant the temporary pass, then mark applied.
        requests().whereEqualTo("state", "approved").addSnapshotListener((qs, e) -> {
            if (qs == null) return;
            for (DocumentSnapshot d : qs.getDocuments()) {
                if (d.get("appliedAt") != null) continue;
                String pkg = d.getString("pkg");
                Long min = d.getLong("minutes");
                if (pkg != null && min != null) {
                    ctl.grantPass(pkg, min.intValue());
                    d.getReference().update("appliedAt", FieldValue.serverTimestamp());
                }
            }
        });
        // Desired state -> reconcile the local gate.
        desiredRef().addSnapshotListener((snap, e) -> {
            if (snap == null || !snap.exists()) return;
            long rev = snap.getLong("rev") != null ? snap.getLong("rev") : 0;
            if (rev == prefs.getLong("desiredRev", -1)) return;
            applyDesired(snap);
            prefs.edit().putLong("desiredRev", rev).apply();
        });
    }

    @SuppressWarnings("unchecked")
    private void applyDesired(DocumentSnapshot snap) {
        Object allowed = snap.get("allowed");
        if (allowed instanceof List) ctl.setAllowed(new TreeSet<>((List<String>) allowed));
        Long openAll = snap.getLong("openAllUntil");
        if (openAll != null) ctl.setOpenAllUntil(openAll);
        Boolean gateOn = snap.getBoolean("gateOn");
        if (gateOn != null && !gateOn) ctl.turnOff();
    }

    // ---- the son asks to open an app ----

    boolean requestOpen(String pkg, String label, int minutes) {
        if (!ready()) return false;
        Map<String, Object> m = new HashMap<>();
        m.put("pkg", pkg);
        m.put("label", label);
        m.put("minutes", (long) minutes);
        m.put("state", "pending");
        m.put("createdAt", FieldValue.serverTimestamp());
        requests().add(m);
        return true;
    }

    // ---- reporting up to the cloud ----

    private void pushReported() {
        if (!ready()) return;
        Map<String, Object> labels = new HashMap<>();
        for (String p : ctl.openableApps()) labels.put(p, ctl.label(p).toString());
        Map<String, Object> passes = new HashMap<>();
        for (Map.Entry<String, Long> e : ctl.passes().entrySet()) passes.put(e.getKey(), e.getValue());
        Map<String, Object> data = new HashMap<>();
        data.put("name", Build.MODEL);
        data.put("gateOn", ctl.isOn());
        data.put("allowed", new ArrayList<>(ctl.allowed()));
        data.put("passes", passes);
        data.put("openAllUntil", ctl.openAllUntil());
        data.put("appLabels", labels);
        data.put("battery", battery());
        data.put("updatedAt", FieldValue.serverTimestamp());
        reportedRef().set(data, SetOptions.merge());
    }

    private void pushUsage() {
        if (!ready()) return;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
        Map<String, Long> use = ctl.usageByPackage(cal.getTimeInMillis());
        Map<String, Object> apps = new HashMap<>();
        Map<String, Object> labels = new HashMap<>();
        long total = 0;
        for (Map.Entry<String, Long> e : use.entrySet()) {
            apps.put(e.getKey(), e.getValue());
            labels.put(e.getKey(), ctl.label(e.getKey()).toString());
            total += e.getValue();
        }
        Map<String, Object> data = new HashMap<>();
        data.put("apps", apps);
        data.put("labels", labels);
        data.put("total", total);
        data.put("updatedAt", FieldValue.serverTimestamp());
        String day = new SimpleDateFormat("yyyyMMdd", Locale.US).format(System.currentTimeMillis());
        usageRef(day).set(data, SetOptions.merge());
    }

    private int battery() {
        BatteryManager bm = c.getSystemService(BatteryManager.class);
        return bm != null ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;
    }

    // ---- references ----

    private DocumentReference family() { return db.collection("families").document(fid); }
    private DocumentReference devRef(String d) { return family().collection("devices").document(d); }
    private DocumentReference reportedRef() {
        return devRef(did).collection("reported").document("current");
    }
    private DocumentReference desiredRef() {
        return devRef(did).collection("desired").document("current");
    }
    private DocumentReference usageRef(String day) { return devRef(did).collection("usage").document(day); }
    private CollectionReference requests() { return devRef(did).collection("requests"); }

    private static boolean notBlank(String s) { return s != null && !s.trim().isEmpty() && !s.contains("YOUR"); }
}
