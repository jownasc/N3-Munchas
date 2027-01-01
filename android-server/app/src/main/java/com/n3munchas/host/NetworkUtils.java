package com.n3munchas.host;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.PowerManager;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/** Descoberta do IP real do celular na Wi-Fi (sem precisar de permissão de localização). */
public final class NetworkUtils {
    private NetworkUtils() {
    }

    public static final class WifiInfo {
        public final boolean wifi;
        public final String ipv4;

        WifiInfo(boolean wifi, String ipv4) {
            this.wifi = wifi;
            this.ipv4 = ipv4;
        }
    }

    public static WifiInfo getWifiInfo(Context context) {
        String ip = null;
        boolean wifiTransport = false;
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm != null) {
            try {
                Network active = cm.getActiveNetwork();
                if (active != null) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                    wifiTransport = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                    if (wifiTransport) {
                        LinkProperties lp = cm.getLinkProperties(active);
                        if (lp != null) ip = pickIpv4(lp.getLinkAddresses());
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }
        if (ip == null) ip = findWifiInterfaceIpv4();
        return new WifiInfo(ip != null || wifiTransport, ip);
    }

    private static String pickIpv4(List<LinkAddress> addresses) {
        String fallback = null;
        if (addresses == null) return null;
        for (LinkAddress la : addresses) {
            InetAddress addr = la.getAddress();
            if (!(addr instanceof Inet4Address)) continue;
            if (addr.isLoopbackAddress() || addr.isLinkLocalAddress()) continue;
            if (addr.isSiteLocalAddress()) return addr.getHostAddress();
            if (fallback == null) fallback = addr.getHostAddress();
        }
        return fallback;
    }

    /**
     * Enumera interfaces Wi-Fi/roteador do próprio aparelho. Funciona também quando a
     * Wi-Fi local não tem internet (o Android mantém os dados móveis como rede padrão)
     * ou quando o usuário ativou manualmente o roteador do celular.
     */
    private static String findWifiInterfaceIpv4() {
        String fallback = null;
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface ni = ifaces.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.ROOT);
                boolean wifiLike = name.startsWith("wlan") || name.startsWith("wifi")
                        || name.startsWith("swlan") || name.startsWith("softap")
                        || name.startsWith("ap");
                if (!wifiLike) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (!(addr instanceof Inet4Address)) continue;
                    if (addr.isLoopbackAddress() || addr.isLinkLocalAddress()) continue;
                    if (addr.isSiteLocalAddress()) return addr.getHostAddress();
                    if (fallback == null) fallback = addr.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    public static boolean isIgnoringBatteryOptimizations(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
    }
}
