package local.filehub.android;

interface RemoteCall<T> {
    T run(RemoteClient client) throws Exception;
}
