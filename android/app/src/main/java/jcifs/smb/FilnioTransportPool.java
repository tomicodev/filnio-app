package jcifs.smb;

import java.net.InetAddress;
import java.util.HashSet;
import java.util.Set;
import jcifs.Address;
import jcifs.CIFSContext;

/** A per-client pool: hard cancellation cannot disconnect a different reader or a write. */
public final class FilnioTransportPool extends SmbTransportPoolImpl {
    // jcifs-ng 2.1.10's disconnect(true) skips doDisconnect in negotiating state 1.
    // This version-pinned adapter closes the owned socket first, including that state.
    private static final java.lang.reflect.Field SOCKET;
    static {
        try {
            SOCKET = SmbTransportImpl.class.getDeclaredField("socket");
            SOCKET.setAccessible(true);
        } catch (ReflectiveOperationException incompatibleLibrary) {
            throw new ExceptionInInitializerError(incompatibleLibrary);
        }
    }
    private final Set<SmbTransportImpl> active = new HashSet<>();
    private boolean aborted;

    @Override public SmbTransportImpl getSmbTransport(CIFSContext context, Address address, int port,
            InetAddress localAddress, int localPort, String hostName, boolean exclusive, boolean signing) {
        SmbTransportImpl transport = super.getSmbTransport(context, address, port, localAddress,
                localPort, hostName, exclusive, signing);
        synchronized (active) {
            if (!aborted) { active.add(transport); return transport; }
        }
        hardClose(transport);
        transport.close();
        throw new IllegalStateException("SMB read cancelled");
    }

    public void abort() {
        Set<SmbTransportImpl> closing;
        synchronized (active) { aborted = true; closing = new HashSet<>(active); active.clear(); }
        for (SmbTransportImpl transport : closing)
            hardClose(transport);
    }

    private static void hardClose(SmbTransportImpl transport) {
        try {
            java.net.Socket socket = (java.net.Socket) SOCKET.get(transport);
            if (socket != null) socket.close();
        } catch (Exception ignored) { }
        try { transport.disconnect(true); } catch (Exception ignored) { }
    }
}
