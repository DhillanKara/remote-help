package app.remotehelp.tv;

import android.app.Activity;
import android.graphics.Color;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int GREEN = Color.rgb(101, 220, 139);
    private static final int RED = Color.rgb(255, 105, 105);
    private static final int AMBER = Color.rgb(255, 196, 92);
    /** How long to show "starting" after asking Tailscale to connect. */
    private static final long VPN_WAIT_MS = 20000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> resolving = new HashSet<>();
    private TextView status, subtitle, vpn, address;
    private Button enable;
    private NsdManager nsd;
    private NsdManager.DiscoveryListener discovery;
    private String serviceName, connectionAddress;
    private boolean resumed, wasOn;
    private long vpnRequestedAt;
    /** Why debugging couldn't be switched on, shown on the Debug line. Null when fine. */
    private String debugProblem;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            updateStatus();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(17);
        root.setPadding(80, 32, 80, 32);
        root.setBackgroundColor(Color.rgb(19, 17, 28));
        setContentView(root);

        root.addView(text("Remote help", 36));
        status = text("", 58);
        status.setPadding(0, 20, 0, 8);
        root.addView(status);
        subtitle = text("", 18);
        root.addView(subtitle);
        vpn = text("VPN: —", 30);
        vpn.setPadding(0, 24, 0, 0);
        root.addView(vpn);
        address = text("Debug: —", 30);
        address.setPadding(0, 8, 0, 32);
        root.addView(address);

        enable = new Button(this);
        enable.setText("Enable remote help");
        enable.setTextSize(25);
        enable.setAllCaps(false);
        enable.setPadding(36, 14, 36, 14);
        root.addView(enable, new LinearLayout.LayoutParams(640, -2));
        enable.setOnClickListener(v -> enable());
        enable.requestFocus();

        nsd = getSystemService(NsdManager.class);
        BootReceiver.scheduleWatchdog(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        startDiscovery();
        handler.post(refresh);
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacksAndMessages(null);
        stopDiscovery();
        super.onPause();
    }

    /** One press switches on both wireless debugging and the VPN. */
    private void enable() {
        int r = Remote.enableDebug(this);
        if (!Remote.vpnOn(this)) {
            if (Remote.tailscaleInstalled(this)) {
                Remote.startVpn(this);
                vpnRequestedAt = SystemClock.elapsedRealtime();
            }
        }
        if (r == Remote.NO_PERMISSION) debugProblem = "one-time permission needed";
        else if (r == Remote.NO_DEV_OPTIONS) debugProblem = "switch Developer options on first";
        else if (r == Remote.FAILED) debugProblem = "could not switch on";
        else debugProblem = null;
        updateStatus();
    }

    private void updateStatus() {
        boolean debug = Remote.debugOn(this);
        boolean vpnUp = Remote.vpnOn(this);
        boolean starting = !vpnUp && vpnRequestedAt != 0
                && SystemClock.elapsedRealtime() - vpnRequestedAt < VPN_WAIT_MS;
        int count = (debug ? 1 : 0) + (vpnUp ? 1 : 0);
        boolean all = count == 2;

        status.setText(all ? "✓" : "×");
        status.setTextColor(all ? GREEN : RED);
        status.setContentDescription(all ? "Remote help enabled" : "Remote help disabled");
        subtitle.setText((all ? "Already enabled" : "Not enabled") + " (" + count + "/2)");

        if (vpnUp) {
            vpn.setText("VPN: Active");
            vpn.setTextColor(GREEN);
            vpnRequestedAt = 0;
        } else if (starting) {
            vpn.setText("VPN: starting…");
            vpn.setTextColor(AMBER);
        } else if (!Remote.tailscaleInstalled(this)) {
            vpn.setText("VPN: Tailscale not installed");
            vpn.setTextColor(RED);
        } else {
            vpn.setText(vpnRequestedAt != 0 ? "VPN: Disabled — open Tailscale and press Connect" : "VPN: Disabled");
            vpn.setTextColor(RED);
        }

        enable.setEnabled(!all);
        enable.setAlpha(all ? 0.4f : 1f);
        if (!all && !enable.hasFocus()) enable.requestFocus();

        if (!debug) {
            connectionAddress = null;
            serviceName = null;
            if (debugProblem != null) {
                address.setText("Debug: " + debugProblem);
            } else {
                address.setText("Debug: Disabled");
            }
            address.setTextColor(RED);
        } else {
            debugProblem = null;
            if (connectionAddress != null) {
                String host = connectionAddress.substring(0, connectionAddress.lastIndexOf(':'));
                if (!localAddresses().contains(host)) connectionAddress = null;
            }
            if (connectionAddress != null) {
                address.setText("Debug: " + connectionAddress);
                address.setTextColor(GREEN);
            } else {
                address.setText("Debug: finding IP and port…");
                address.setTextColor(AMBER);
            }
            if (!wasOn && resumed) {
                stopDiscovery();
                startDiscovery();
            }
        }
        wasOn = debug;
    }

    // --- Finding this TV's wireless-debugging address and port (unchanged from 1.6) ---

    private void startDiscovery() {
        if (nsd == null || discovery != null) return;
        discovery = new NsdManager.DiscoveryListener() {
            @Override public void onDiscoveryStarted(String type) {}
            @Override public void onDiscoveryStopped(String type) {}
            @Override public void onStartDiscoveryFailed(String type, int code) {}
            @Override public void onStopDiscoveryFailed(String type, int code) {}
            @Override public void onServiceFound(NsdServiceInfo info) {
                runOnUiThread(() -> resolve(info));
            }
            @Override public void onServiceLost(NsdServiceInfo info) {
                runOnUiThread(() -> {
                    if (info.getServiceName().equals(serviceName)) {
                        connectionAddress = null;
                        serviceName = null;
                        updateStatus();
                    }
                });
            }
        };
        try {
            nsd.discoverServices("_adb-tls-connect._tcp.", NsdManager.PROTOCOL_DNS_SD, discovery);
        } catch (RuntimeException e) {
            discovery = null;
        }
    }

    private void stopDiscovery() {
        if (nsd != null && discovery != null) {
            try { nsd.stopServiceDiscovery(discovery); } catch (RuntimeException ignored) {}
        }
        discovery = null;
        resolving.clear();
    }

    private void resolve(NsdServiceInfo info) {
        if (!resumed || !resolving.add(info.getServiceName())) return;
        try {
            nsd.resolveService(info, new NsdManager.ResolveListener() {
                @Override public void onResolveFailed(NsdServiceInfo i, int code) {
                    runOnUiThread(() -> {
                        resolving.remove(info.getServiceName());
                        if (resumed) handler.postDelayed(() -> resolve(info), 1000);
                    });
                }
                @Override public void onServiceResolved(NsdServiceInfo i) {
                    runOnUiThread(() -> {
                        resolving.remove(info.getServiceName());
                        if (!resumed || i.getHost() == null) return;
                        String host = i.getHost().getHostAddress();
                        if (!localAddresses().contains(host)) return;
                        serviceName = i.getServiceName();
                        connectionAddress = host + ":" + i.getPort();
                        updateStatus();
                    });
                }
            });
        } catch (RuntimeException e) {
            resolving.remove(info.getServiceName());
        }
    }

    private Set<String> localAddresses() {
        Set<String> out = new HashSet<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!a.isLoopbackAddress() && a.getHostAddress() != null) out.add(a.getHostAddress());
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    private TextView text(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setGravity(17);
        return t;
    }
}
