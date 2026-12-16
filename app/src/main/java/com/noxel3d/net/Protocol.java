package com.noxel3d.net;

import java.io.DataOutputStream;
import java.io.IOException;

/** Ports and message types for LAN play. */
public final class Protocol {

    private Protocol() {}

    /** UDP port for host discovery broadcasts. */
    public static final int DISCOVERY_PORT = 45454;
    /** TCP port the host listens on for players. */
    public static final int GAME_PORT = 45455;
    public static final String BEACON_PREFIX = "NOXEL1";

    // Client to server
    public static final byte C_HELLO = 1;
    public static final byte C_POS = 2;
    public static final byte C_BREAK = 3;

    // Server to client
    public static final byte S_WELCOME = 10;
    public static final byte S_PLAYER_JOIN = 11;
    public static final byte S_PLAYER_POS = 12;
    public static final byte S_PLAYER_LEAVE = 13;
    public static final byte S_BLOCK = 14;
    /** Sent by the host every few seconds, so a silent connection can be detected. */
    public static final byte S_PING = 15;

    /** Writes one message body. */
    public interface Writer {
        void write(DataOutputStream out) throws IOException;
    }
}
