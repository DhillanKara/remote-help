package app.remotehelp.tv;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.provider.Settings;
import android.util.Log;

/** The two things remote help needs: wireless debugging on, and the Tailscale VPN up. */
final class Remote {
    static final String TAG = "RemoteHelp";
    static final String WIFI_ADB = "adb_wifi_enabled";
    static final String DEV_OPTIONS = "development_settings_enabled";
    static final String TAILSCALE = "com.tailscale.ipn";

    /** Result of {@link #enableDebug}. */
    static final int OK = 0, NO_PERMISSION = 1, NO_DEV_OPTIONS = 2, FAILED = 3;

    private Remote() {}

    static boolean debugOn(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), WIFI_ADB, 0) == 1;
    }

    static boolean permissionGranted(Context c) {
        return c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED;
    }

    static int enableDebug(Context c) {
        if (debugOn(c)) return OK;
        if (!permissionGranted(c)) return NO_PERMISSION;
        if (Settings.Global.getInt(c.getContentResolver(), DEV_OPTIONS, 0) != 1) return NO_DEV_OPTIONS;
        try {
            return Settings.Global.putInt(c.getContentResolver(), WIFI_ADB, 1) ? OK : FAILED;
        } catch (SecurityException e) {
            return NO_PERMISSION;
        }
    }

    /** True when a VPN network (Tailscale is the only VPN on this TV) is connected. */
    static boolean vpnOn(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        if (cm == null) return false;
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
        }
        return false;
    }

    static boolean tailscaleInstalled(Context c) {
        try {
            c.getPackageManager().getPackageInfo(TAILSCALE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Ask Tailscale to connect, using its documented CONNECT_VPN intent. Safe to repeat. */
    static void startVpn(Context c) {
        Intent i = new Intent("com.tailscale.ipn.CONNECT_VPN");
        i.setClassName(TAILSCALE, "com.tailscale.ipn.IPNReceiver");
        i.addFlags(Intent.FLAG_RECEIVER_FOREGROUND | Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        try {
            c.sendBroadcast(i);
            Log.i(TAG, "Asked Tailscale to connect");
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not ask Tailscale to connect", e);
        }
    }

    /** Background check: switch on whatever is off. Used at boot and every 15 minutes. */
    static void ensure(Context c) {
        if (!debugOn(c)) {
            int r = enableDebug(c);
            Log.i(TAG, "Wireless debugging was off, enable result " + r);
        }
        if (!vpnOn(c) && tailscaleInstalled(c)) {
            Log.i(TAG, "VPN was off");
            startVpn(c);
        }
    }
}
