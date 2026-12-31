package org.family.focusgate;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** The parent's control panel. Everything that changes the gate is behind the PIN. */
public class MainActivity extends Activity {
    private static final String ZALO = "com.zing.zalo";
    private Controller ctl;
    private LinearLayout page;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ctl = new Controller(this);
    }

    @Override protected void onResume() {
        super.onResume();
        ctl.apply();
        CloudSync.get(this).start();
        show();
    }

    private void show() {
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        page.setPadding(pad, pad, pad, pad);
        ScrollView s = new ScrollView(this);
        s.addView(page);
        setContentView(s);

        if (!ctl.isOwner()) { text(getString(R.string.not_ready), 17); return; }
        if (!ctl.isOn()) showSetup(); else showPanel();
    }

    // ---- first-time setup ----

    private void showSetup() {
        text(getString(R.string.setup_title), 22);
        text(getString(R.string.agreement), 15);
        text(getString(R.string.choose_apps), 18);
        List<CheckBox> boxes = appChecklist(ctl.allowed());

        CheckBox agree = new CheckBox(this);
        agree.setText(R.string.i_agree);
        agree.setPadding(0, 40, 0, 40);
        page.addView(agree);

        text(getString(R.string.pin_help), 15);
        EditText pin = pinField(R.string.new_pin);
        EditText again = pinField(R.string.repeat_pin);
        page.addView(pin);
        page.addView(again);
        button(R.string.turn_on, v -> {
            if (!agree.isChecked()) { toast(R.string.must_agree); return; }
            String p = pin.getText().toString();
            if (!Gate.validPin(p)) { toast(R.string.pin_rule); return; }
            if (!p.equals(again.getText().toString())) { toast(R.string.pin_mismatch); return; }
            ctl.turnOn(chosen(boxes), p);
            show();
        });
    }

    // ---- running panel ----

    private void showPanel() {
        text(getString(R.string.gate_on), 22);
        long openAll = ctl.openAllUntil();
        if (openAll > System.currentTimeMillis()) {
            text(getString(R.string.updating_until, time(openAll)), 15);
        }
        StringBuilder al = new StringBuilder();
        for (String p : ctl.allowed()) al.append("\n• ").append(ctl.label(p));
        text(getString(R.string.allowed_list, al.length() == 0 ? " —" : al.toString()), 15);

        Map<String, Long> passes = ctl.passes();
        if (!passes.isEmpty()) {
            StringBuilder ps = new StringBuilder();
            for (Map.Entry<String, Long> e : passes.entrySet()) {
                ps.append("\n• ").append(ctl.label(e.getKey()))
                  .append(" – ").append(time(e.getValue()));
            }
            text(getString(R.string.passes_list, ps.toString()), 15);
        }
        text(getString(R.string.agreed_on, time(ctl.agreedAt())), 13);

        CloudSync cloud = CloudSync.get(this);
        if (cloud.isEnabled()) {
            // The son can ask (no PIN); the parent approves remotely from the web.
            button(R.string.req_open, v -> chooseAppToRequest());
        }
        button(R.string.temp_open, v -> askPin(this::chooseAppToOpen));
        button(R.string.manage_allowed, v -> askPin(this::showManage));
        button(R.string.usage_title, v -> askPin(this::showUsage));
        if (cloud.isEnabled()) {
            button(R.string.pair_connect, v -> askPin(this::showPairingCode));
        }
        if (openAll > System.currentTimeMillis()) {
            button(R.string.end_updates, v -> { ctl.endUpdates(); show(); });
        } else {
            button(R.string.open_updates, v -> askPin(() -> { ctl.openEverythingForUpdates(); show(); }));
        }
        text(getString(R.string.off_help), 13);
        button(R.string.turn_off, v -> askPin(() ->
                confirm(R.string.off_ask, () -> { ctl.turnOff(); show(); })));
    }

    // ---- temporarily open one app ----

    private void chooseAppToOpen() {
        List<String> blocked = new ArrayList<>(
                Gate.blockedNow(ctl.openableApps(), ctl.essentialApps(), ctl.allowed(),
                        ctl.passes(), ctl.openAllUntil(), System.currentTimeMillis()));
        if (blocked.isEmpty()) { toast(R.string.nothing_blocked); return; }
        blocked.sort((a, b) -> ctl.label(a).toString().compareToIgnoreCase(ctl.label(b).toString()));
        String[] names = new String[blocked.size()];
        for (int i = 0; i < names.length; i++) names[i] = ctl.label(blocked.get(i)).toString();
        new AlertDialog.Builder(this).setTitle(R.string.temp_open)
                .setItems(names, (d, i) -> chooseMinutes(blocked.get(i))).show();
    }

    private void chooseMinutes(String pkg) {
        final int[] mins = { 10, 30, 60 };
        String[] labels = new String[mins.length];
        for (int i = 0; i < mins.length; i++) labels[i] = getString(R.string.n_minutes, mins[i]);
        new AlertDialog.Builder(this).setTitle(ctl.label(pkg))
                .setItems(labels, (d, i) -> { ctl.grantPass(pkg, mins[i]); show(); }).show();
    }

    // ---- the son asks the parent to open an app (no PIN; parent approves remotely) ----

    private void chooseAppToRequest() {
        List<String> blocked = new ArrayList<>(
                Gate.blockedNow(ctl.openableApps(), ctl.essentialApps(), ctl.allowed(),
                        ctl.passes(), ctl.openAllUntil(), System.currentTimeMillis()));
        if (blocked.isEmpty()) { toast(R.string.nothing_blocked); return; }
        blocked.sort((a, b) -> ctl.label(a).toString().compareToIgnoreCase(ctl.label(b).toString()));
        String[] names = new String[blocked.size()];
        for (int i = 0; i < names.length; i++) names[i] = ctl.label(blocked.get(i)).toString();
        new AlertDialog.Builder(this).setTitle(R.string.req_open)
                .setItems(names, (d, i) -> requestMinutes(blocked.get(i))).show();
    }

    private void requestMinutes(String pkg) {
        final int[] mins = { 10, 30, 60 };
        String[] labels = new String[mins.length];
        for (int i = 0; i < mins.length; i++) labels[i] = getString(R.string.n_minutes, mins[i]);
        new AlertDialog.Builder(this).setTitle(ctl.label(pkg))
                .setItems(labels, (d, i) -> {
                    boolean ok = CloudSync.get(this)
                            .requestOpen(pkg, ctl.label(pkg).toString(), mins[i]);
                    toast(ok ? R.string.req_sent : R.string.req_fail);
                }).show();
    }

    private void showPairingCode() {
        String code = CloudSync.get(this).showPairingCode();
        if (code == null) { toast(R.string.cloud_off); return; }
        new AlertDialog.Builder(this).setTitle(R.string.pair_connect)
                .setMessage(getString(R.string.pair_code, code))
                .setPositiveButton(android.R.string.ok, null).show();
    }

    // ---- change the standing allow list ----

    private void showManage() {
        page = freshPage();
        text(getString(R.string.manage_title), 20);
        List<CheckBox> boxes = appChecklist(ctl.allowed());
        button(R.string.save, v -> { ctl.setAllowed(chosen(boxes)); show(); });
        button(android.R.string.cancel, v -> show());
    }

    // ---- usage report (reached only after the PIN) ----

    private void showUsage() {
        page = freshPage();
        text(getString(R.string.usage_title), 22);
        if (!ctl.hasUsageAccess()) {
            text(getString(R.string.usage_need_access), 15);
            button(R.string.open_settings,
                    v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
            button(android.R.string.cancel, v -> show());
            return;
        }
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
        usageSection(R.string.usage_today, cal.getTimeInMillis());
        usageSection(R.string.usage_week, System.currentTimeMillis() - 7L * 24 * 60 * Gate.MINUTE);
        button(android.R.string.cancel, v -> show());
    }

    private void usageSection(int heading, long start) {
        text(getString(heading), 18);
        List<String[]> rows = ctl.usageSince(start);
        if (rows.isEmpty()) { text(getString(R.string.usage_none), 14); return; }
        int shown = 0;
        for (String[] r : rows) {
            if (shown++ >= 15) break;
            int[] hm = Gate.hoursMinutes(Long.parseLong(r[1]));
            text("• " + r[0] + "  —  " + dur(hm), 15);
        }
    }

    private String dur(int[] hm) {
        if (hm[0] > 0) return getString(R.string.dur_hm, hm[0], hm[1]);
        return getString(R.string.dur_m, hm[1]);
    }

    private LinearLayout freshPage() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        p.setPadding(pad, pad, pad, pad);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        setContentView(sv);
        return p;
    }

    // ---- shared pieces ----

    /** A checkbox per launchable app; essentials are forced on, Zalo starts on. */
    private List<CheckBox> appChecklist(Set<String> current) {
        Set<String> essential = ctl.essentialApps();
        List<CheckBox> boxes = new ArrayList<>();
        List<String> apps = new ArrayList<>(ctl.openableApps());
        apps.sort((a, b) -> ctl.label(a).toString().compareToIgnoreCase(ctl.label(b).toString()));
        for (String p : apps) {
            boolean keep = essential.contains(p);
            CheckBox box = new CheckBox(this);
            box.setText(keep ? getString(R.string.always_on, ctl.label(p)) : ctl.label(p));
            box.setTag(p);
            box.setChecked(keep || p.equals(ZALO) || current.contains(p));
            box.setEnabled(!keep);
            page.addView(box);
            boxes.add(box);
        }
        return boxes;
    }

    private Set<String> chosen(List<CheckBox> boxes) {
        Set<String> out = new TreeSet<>();
        for (CheckBox b : boxes) if (b.isChecked()) out.add((String) b.getTag());
        return out;
    }

    private void askPin(Runnable then) {
        if (System.currentTimeMillis() < ctl.pinBlockedUntil()) { pinBlocked(); return; }
        EditText pin = pinField(R.string.enter_pin);
        new AlertDialog.Builder(this).setTitle(R.string.enter_pin).setView(pin)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    if (ctl.tryPin(pin.getText().toString())) then.run();
                    else if (System.currentTimeMillis() < ctl.pinBlockedUntil()) pinBlocked();
                    else toast(R.string.wrong_pin);
                }).show();
    }

    private void pinBlocked() {
        Toast.makeText(this, getString(R.string.pin_blocked, time(ctl.pinBlockedUntil())),
                Toast.LENGTH_LONG).show();
    }

    private void confirm(int message, Runnable then) {
        new AlertDialog.Builder(this).setMessage(message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> then.run()).show();
    }

    private String time(long t) {
        return DateUtils.formatDateTime(this, t,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH);
    }

    private void text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setPadding(0, 16, 0, 16);
        page.addView(t);
    }

    private void button(int label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        page.addView(b);
    }

    private EditText pinField(int hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        return e;
    }

    private void toast(int s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
