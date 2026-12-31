package org.family.focuslock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Runs at boot, after an update, and when a timer ends. */
public class TickReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { new Policy(c).tick(); }
}
