package org.family.focusgate;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Runs at boot, after an update, and when a temporary pass is due to expire. */
public class TickReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        new Controller(c).apply();
        CloudSync.get(c).start();
    }
}
