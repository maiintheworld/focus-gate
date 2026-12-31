package org.family.focuslock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.os.Bundle;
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
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.family.focuslock.Rules.Mode;

public class MainActivity extends Activity {
    private static final String ZALO = "com.zing.zalo";
    private Policy policy;
    private LinearLayout page;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        policy = new Policy(this);
    }

    @Override protected void onResume() {
        super.onResume();
        policy.tick();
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

        if (!policy.isOwner()) { text(getString(R.string.not_ready), 17); return; }
        if (policy.mode() == Mode.OPEN) showSetup(); else showStatus();
    }

    private void showSetup() {
        text(getString(R.string.setup_title), 22);
        text(getString(R.string.agreement), 16);
        text(getString(R.string.choose_apps), 18);

        Set<String> essential = policy.essentialApps();
        Set<String> before = policy.allowed();
        List<CheckBox> boxes = new ArrayList<>();
        List<String> apps = new ArrayList<>(policy.openableApps());
        apps.sort((a, b) -> label(a).compareToIgnoreCase(label(b)));
        for (String p : apps) {
            if (p.equals(getPackageName())) continue;
            // Zalo is kept on by default so his contacts flow keeps working, but stays a tick
            // he can clear. Phone, Messages and system parts are forced on.
            boolean keep = essential.contains(p);
            CheckBox box = new CheckBox(this);
            box.setText(keep ? getString(R.string.always_on, label(p)) : label(p));
            box.setTag(p);
            box.setChecked(keep || p.equals(ZALO) || before.contains(p));
            box.setEnabled(!keep);
            page.addView(box);
            boxes.add(box);
        }

        CheckBox agree = new CheckBox(this);
        agree.setText(R.string.i_agree);
        agree.setPadding(0, 40, 0, 40);
        page.addView(agree);

        button(R.string.try_it, v -> {
            if (!agreed(agree)) return;
            policy.startTrial(chosen(boxes));
            show();
        });
        text(getString(R.string.pin_help), 16);
        EditText pin = pinField(R.string.new_pin);
        EditText again = pinField(R.string.repeat_pin);
        page.addView(pin);
        page.addView(again);
        button(R.string.lock_now, v -> {
            if (!agreed(agree)) return;
            String p = pin.getText().toString();
            if (!Rules.validPin(p)) { toast(R.string.pin_rule); return; }
            if (!p.equals(again.getText().toString())) { toast(R.string.pin_mismatch); return; }
            policy.lock(chosen(boxes), p);
            show();
        });
        button(R.string.remove, v -> confirm(R.string.remove_ask, () -> { policy.end(); show(); }));
    }

    private void showStatus() {
        Mode m = policy.mode();
        text(getString(m == Mode.TRIAL ? R.string.trial_on
                : m == Mode.UPDATING ? R.string.updating_on : R.string.locked_on), 22);
        if (policy.until() > 0) text(getString(R.string.until, time(policy.until())), 16);
        StringBuilder names = new StringBuilder();
        for (String p : policy.allowed()) names.append("\n• ").append(label(p));
        text(getString(R.string.allowed_list, names), 16);
        text(getString(R.string.agreed_on, time(policy.agreedAt())), 14);

        if (m == Mode.TRIAL) {
            button(R.string.stop_trial, v -> { policy.open(); show(); });
            return;
        }
        if (m == Mode.UPDATING) button(R.string.relock, v -> { policy.relock(); show(); });
        if (m == Mode.LOCKED) button(R.string.update_apps, v -> askPin(policy::startUpdates));
        button(R.string.unlock, v -> askPin(policy::open));

        // Only the PIN holder can end the agreement and remove the app. There is no other exit.
        text(getString(R.string.end_help), 14);
        button(R.string.ask_end, v -> askPin(() ->
                confirm(R.string.end_ask, () -> { policy.end(); show(); })));
    }

    private void askPin(Runnable then) {
        if (System.currentTimeMillis() < policy.pinBlockedUntil()) { pinBlocked(); return; }
        EditText pin = pinField(R.string.enter_pin);
        new AlertDialog.Builder(this).setTitle(R.string.enter_pin).setView(pin)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    if (policy.tryPin(pin.getText().toString())) { then.run(); show(); }
                    else if (System.currentTimeMillis() < policy.pinBlockedUntil()) pinBlocked();
                    else toast(R.string.wrong_pin);
                }).show();
    }

    private void pinBlocked() {
        Toast.makeText(this, getString(R.string.pin_blocked, time(policy.pinBlockedUntil())),
                Toast.LENGTH_LONG).show();
    }

    private void confirm(int message, Runnable then) {
        new AlertDialog.Builder(this).setMessage(message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> then.run()).show();
    }

    private boolean agreed(CheckBox agree) {
        if (!agree.isChecked()) toast(R.string.must_agree);
        return agree.isChecked();
    }

    private Set<String> chosen(List<CheckBox> boxes) {
        Set<String> out = new TreeSet<>();
        for (CheckBox b : boxes) if (b.isChecked()) out.add((String) b.getTag());
        return out;
    }

    private String label(String p) {
        PackageManager pm = getPackageManager();
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return p;
        }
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
