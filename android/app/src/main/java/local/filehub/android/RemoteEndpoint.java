package local.filehub.android;

final class RemoteEndpoint {
    final String protocol;
    final String host;
    final int port;

    RemoteEndpoint(String protocol, String host, int port) {
        this.protocol = protocol;
        this.host = host;
        this.port = port;
    }
}
