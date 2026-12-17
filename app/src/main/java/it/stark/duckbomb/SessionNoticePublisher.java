package it.stark.duckbomb;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

/** One-way publication of a public game-session label over the current local Wi-Fi. */
final class SessionNoticePublisher {
    enum Result { NOT_CONFIGURED, NO_LOCAL_WIFI, ACKNOWLEDGED, FAILED }
    private SessionNoticePublisher() {}

    /** Tracks the single in-flight socket so ending the local session cancels pending I/O. */
    static final class Attempt {
        private boolean cancelled;
        private Socket socket;

        synchronized boolean attach(Socket candidate) {
            if (cancelled) return false;
            socket = candidate;
            return true;
        }
        synchronized boolean isCancelled() { return cancelled; }
        synchronized void cancel() {
            cancelled = true;
            if (socket != null) {
                try { socket.close(); } catch (java.io.IOException ignored) {}
                socket = null;
            }
        }
    }

    static Result publish(Context context, String identifier) {
        return publish(context, identifier, new Attempt());
    }

    static Result publish(Context context, String identifier, Attempt attempt) {
        if (attempt.isCancelled()) return Result.FAILED;
        String configured = context.getSharedPreferences("diagnostic_reference", Context.MODE_PRIVATE)
                .getString("ipv4_note", "");
        byte[] destination = privateAddress(configured);
        if (destination == null) return Result.NOT_CONFIGURED;
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return Result.NO_LOCAL_WIFI;
            for (Network network : cm.getAllNetworks()) {
                if (attempt.isCancelled()) return Result.FAILED;
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
                LinkProperties links = cm.getLinkProperties(network);
                if (links == null) continue;
                boolean onLink = false;
                for (LinkAddress link : links.getLinkAddresses()) {
                    if (link.getAddress() instanceof Inet4Address
                            && sameSubnet(link.getAddress().getAddress(), destination, link.getPrefixLength())
                            && !java.util.Arrays.equals(link.getAddress().getAddress(), destination)) {
                        onLink = true;
                        break;
                    }
                }
                if (!onLink) continue;
                try (Socket socket = network.getSocketFactory().createSocket()) {
                    if (!attempt.attach(socket)) return Result.FAILED;
                    socket.connect(new InetSocketAddress(InetAddress.getByAddress(destination),
                            SessionNoticeTransport.PORT), 2000);
                    if (attempt.isCancelled()) return Result.FAILED;
                    return SessionNoticeTransport.publish(socket, identifier)
                            ? Result.ACKNOWLEDGED : Result.FAILED;
                }
            }
            return Result.NO_LOCAL_WIFI;
        } catch (Exception e) {
            return Result.FAILED;
        }
    }

    static byte[] privateAddress(String text) {
        if (text == null) return null;
        String[] parts = text.trim().split("\\.", -1);
        if (parts.length != 4) return null;
        int[] a = new int[4];
        for (int i = 0; i < 4; i++) {
            if (!parts[i].matches("[0-9]{1,3}")) return null;
            a[i] = Integer.parseInt(parts[i]);
            if (a[i] > 255) return null;
        }
        if (!(a[0] == 10 || (a[0] == 172 && a[1] >= 16 && a[1] <= 31)
                || (a[0] == 192 && a[1] == 168))) return null;
        return new byte[]{(byte)a[0], (byte)a[1], (byte)a[2], (byte)a[3]};
    }

    static boolean sameSubnet(byte[] local, byte[] remote, int prefix) {
        if (local.length != 4 || remote.length != 4 || prefix < 1 || prefix > 32) return false;
        for (int i = 0; i < prefix; i++) {
            int mask = 1 << (7 - i % 8);
            if ((local[i / 8] & mask) != (remote[i / 8] & mask)) return false;
        }
        return true;
    }
}
