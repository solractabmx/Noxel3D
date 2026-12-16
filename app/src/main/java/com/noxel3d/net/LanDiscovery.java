package com.noxel3d.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds hosts on the local network. A host broadcasts a short beacon once a second
 * over UDP. All socket creation happens on background threads, never on the UI thread.
 */
public final class LanDiscovery {

    public static final class HostInfo {
        public final String name;
        public final String mode;
        public final String address;
        public final int port;
        final long lastSeen;

        HostInfo(String name, String mode, String address, int port, long lastSeen) {
            this.name = name;
            this.mode = mode;
            this.address = address;
            this.port = port;
            this.lastSeen = lastSeen;
        }
    }

    private static final long HOST_TIMEOUT_MS = 4000L;

    private final Map<String, HostInfo> hosts = new ConcurrentHashMap<>();
    private volatile boolean listening;
    private volatile boolean beaconing;
    private volatile DatagramSocket listenSocket;
    private volatile DatagramSocket beaconSocket;

    public synchronized void startListening() {
        if (listening) return;
        listening = true;
        Thread t = new Thread(this::listenThread, "noxel-lan-listen");
        t.setDaemon(true);
        t.start();
    }

    private void listenThread() {
        DatagramSocket s = null;
        try {
            s = new DatagramSocket(null);
            s.setReuseAddress(true);
            s.bind(new InetSocketAddress(Protocol.DISCOVERY_PORT));
            s.setSoTimeout(500);
            listenSocket = s;
            byte[] buf = new byte[512];
            while (listening) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    s.receive(p);
                    String msg = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                    parse(msg, p.getAddress().getHostAddress());
                } catch (SocketTimeoutException e) {
                    // nothing received this half second
                } catch (IOException e) {
                    if (!listening) break;
                }
            }
        } catch (IOException e) {
            // no network or port busy; the list stays empty
        } finally {
            if (s != null) s.close();
            listenSocket = null;
            listening = false;
        }
    }

    private void parse(String msg, String address) {
        String[] parts = msg.split("\\|");
        if (parts.length < 4 || !Protocol.BEACON_PREFIX.equals(parts[0])) return;
        int port;
        try {
            port = Integer.parseInt(parts[3]);
        } catch (NumberFormatException e) {
            return;
        }
        String key = address + ":" + port;
        hosts.put(key, new HostInfo(parts[1], parts[2], address, port, System.currentTimeMillis()));
    }

    /** Hosts seen recently. */
    public List<HostInfo> hosts() {
        long now = System.currentTimeMillis();
        hosts.values().removeIf(h -> now - h.lastSeen > HOST_TIMEOUT_MS);
        return new ArrayList<>(hosts.values());
    }

    public synchronized void startBeacon(String worldName, String mode, int gamePort) {
        if (beaconing) return;
        beaconing = true;
        final byte[] data = (Protocol.BEACON_PREFIX + "|" + clean(worldName) + "|" + mode + "|" + gamePort)
                .getBytes(StandardCharsets.UTF_8);
        Thread t = new Thread(() -> beaconThread(data), "noxel-lan-beacon");
        t.setDaemon(true);
        t.start();
    }

    private void beaconThread(byte[] data) {
        DatagramSocket s = null;
        try {
            s = new DatagramSocket();
            s.setBroadcast(true);
            beaconSocket = s;
            InetAddress broadcast = InetAddress.getByName("255.255.255.255");
            while (beaconing) {
                try {
                    s.send(new DatagramPacket(data, data.length, broadcast, Protocol.DISCOVERY_PORT));
                } catch (IOException e) {
                    // network not ready; try again next second
                }
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    break;
                }
            }
        } catch (IOException e) {
            // no network; nothing to announce
        } finally {
            if (s != null) s.close();
            beaconSocket = null;
            beaconing = false;
        }
    }

    private static String clean(String s) {
        return s.replace('|', ' ').replace('\n', ' ').trim();
    }

    public synchronized void stop() {
        listening = false;
        beaconing = false;
        DatagramSocket l = listenSocket;
        if (l != null) l.close();
        DatagramSocket b = beaconSocket;
        if (b != null) b.close();
        hosts.clear();
    }
}
