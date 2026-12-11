package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/**
 * wake_after_boot_power (config.xml or a theme): some Bluetooth remotes send KEY_POWER when they reconnect after a
 * boot, and Android's short power press puts the TV to sleep seconds after Home appears. Seen on the Skyworth Google
 * TV stick in a Wanbo X5 Pro projector (HP4609, Google TV 14, firmware C3.2.5) with a du operator remote ("ruwido BLE
 * Keyboard"): KEY_POWER about 190 ms after it connected, then "Going to sleep due to power_button" in logcat, and the
 * owner had to press Home to wake it.
 *
 * With the switch on, the first Home of a process listens for ACTION_SCREEN_OFF, registered once per process on the
 * application context, and only while the boot is younger than wake_after_boot_power_seconds (elapsedRealtime). The
 * first screen-off in that window wakes the screen again with a wake lock held about a second: FULL_WAKE_LOCK with
 * ACQUIRE_CAUSES_WAKEUP and ON_AFTER_RELEASE, deprecated but still the one wake-up a non-system app can cause by
 * itself (PowerManager.wakeUp needs DEVICE_POWER, and an activity's turnScreenOn needs an activity started from the
 * background with the screen off). Once per boot, keyed on Settings.Global.BOOT_COUNT as AdbWifiOnBoot does, and the
 * receiver goes as soon as it has acted or the window is over, so a TV put to sleep on purpose later stays asleep.
 * Android 14 may ignore ACQUIRE_CAUSES_WAKEUP for an app targeting API 34 unless its TURN_SCREEN_ON app-op is
 * allowed; a second later the launcher logs whether the screen really came on.
 */
final class WakeAfterBootPower {
    private static final String TAG = "TvHome.BootWake";
    /** The boot already handled, kept with the other once-per-boot records (OpenOnStart.BOOT_PREFS). */
    static final String BOOT_KEY = "wake_after_boot_power_boot";
    static final int MIN_SECONDS = 10;
    static final int MAX_SECONDS = 300;
    /** How long the wake lock is held; ON_AFTER_RELEASE then leaves the screen its usual timeout. */
    static final long HOLD_MS = 1000;
    /** When to read back whether the screen came on, after the wake lock was taken. */
    static final long CHECK_MS = 1500;

    /** Main thread only: start() ran in this process, and the receiver while it is registered. */
    private static boolean started;
    private static BroadcastReceiver receiver;

    private WakeAfterBootPower() {
    }

    /** wake_after_boot_power_seconds kept within 10 to 300. */
    static int clampSeconds(int seconds) {
        return Math.max(MIN_SECONDS, Math.min(MAX_SECONDS, seconds));
    }

    /** Whether {@code elapsedMs} after boot is still inside a window of {@code seconds} (clamped). */
    static boolean inWindow(long elapsedMs, int seconds) {
        return elapsedMs >= 0 && elapsedMs < clampSeconds(seconds) * 1000L;
    }

    /** Whether a screen-off {@code elapsedMs} after boot is the one to undo: in the window, on a boot not handled. */
    static boolean shouldWake(long elapsedMs, int seconds, int boot, int handledBoot) {
        return inWindow(elapsedMs, seconds) && boot >= 0 && boot != handledBoot;
    }

    /** Home's onCreate with the switch on: arms the receiver once per process, and only inside the window. */
    static void start(Context context, int seconds) {
        if (started) return;
        started = true;
        if (!inWindow(SystemClock.elapsedRealtime(), seconds)) return;
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        try {
            // BOOT_COUNT is a Settings read and the record a SharedPreferences load: off the main thread.
            new Thread(() -> {
                try {
                    int boot = OpenOnStart.boot(app);
                    int handled = prefs(app).getInt(BOOT_KEY, -1);
                    if (!shouldWake(SystemClock.elapsedRealtime(), seconds, boot, handled)) return;
                    main.post(() -> arm(app, main, boot, seconds));
                } catch (RuntimeException e) {
                    Log.w(TAG, "wake_after_boot_power: cannot read the boot count: " + e);
                }
            }, "WakeAfterBootPower").start();
        } catch (RuntimeException e) {
            Log.w(TAG, "wake_after_boot_power: not armed: " + e);
        }
    }

    /** On main: listens for the screen going off until the window is over. */
    private static void arm(Context app, Handler main, int boot, int seconds) {
        long left = clampSeconds(seconds) * 1000L - SystemClock.elapsedRealtime();
        if (receiver != null || left <= 0) return;
        BroadcastReceiver off = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (receiver != this) return;
                disarm(app);
                long now = SystemClock.elapsedRealtime();
                if (!inWindow(now, seconds)) return;
                // Saved before the wake, so neither this process nor a Home restarted later in the boot does it twice.
                prefs(app).edit().putInt(BOOT_KEY, boot).apply();
                wake(app, main, now, boot);
            }
        };
        try {
            // A system broadcast, so no export flag is needed (as GuardKeep's screen-on receiver).
            app.registerReceiver(off, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        } catch (RuntimeException e) {
            Log.w(TAG, "wake_after_boot_power: cannot watch screen-off: " + e);
            return;
        }
        receiver = off;
        // The uptime clock stops in sleep, so this may come late; onReceive checks the window itself.
        main.postDelayed(() -> disarm(app), left);
        Log.i(TAG, "wake_after_boot_power: watching for a screen-off in the next " + left / 1000 + " s of boot "
                + boot);
    }

    private static void disarm(Context app) {
        BroadcastReceiver off = receiver;
        if (off == null) return;
        receiver = null;
        try {
            app.unregisterReceiver(off);
        } catch (RuntimeException ignored) {
            // Already gone.
        }
    }

    /** In onReceive, while Android still holds the device awake for the screen-off broadcast. */
    @SuppressWarnings("deprecation")   // FULL_WAKE_LOCK and ACQUIRE_CAUSES_WAKEUP: see the class comment
    private static void wake(Context app, Handler main, long now, int boot) {
        try {
            PowerManager power = app.getSystemService(PowerManager.class);
            if (power == null) return;
            if (power.isInteractive()) {
                Log.i(TAG, "wake_after_boot_power: the screen went off " + now / 1000 + " s after boot " + boot
                        + " and is already back on");
                return;
            }
            PowerManager.WakeLock lock = power.newWakeLock(PowerManager.FULL_WAKE_LOCK
                    | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "TvHome:BootWake");
            lock.setReferenceCounted(false);
            lock.acquire(HOLD_MS);
            Log.i(TAG, "wake_after_boot_power: the screen went off " + now / 1000 + " s after boot " + boot
                    + " (a remote's power key on reconnect?); waking it, once this boot");
            main.postDelayed(() -> {
                if (power.isInteractive()) return;
                Log.w(TAG, "wake_after_boot_power: Android did not turn the screen on; on Android 14 allow the app-op:"
                        + " appops set " + app.getPackageName() + " TURN_SCREEN_ON allow");
            }, CHECK_MS);
        } catch (RuntimeException e) {
            Log.w(TAG, "wake_after_boot_power: cannot wake the screen: " + e);
        }
    }

    private static SharedPreferences prefs(Context app) {
        return app.getSharedPreferences(OpenOnStart.BOOT_PREFS, Context.MODE_PRIVATE);
    }
}
