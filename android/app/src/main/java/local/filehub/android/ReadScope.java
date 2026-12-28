package local.filehub.android;

import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

/** Owns only disposable reads. User-requested writes and background audio have other owners. */
final class ReadScope {
    private static final ThreadLocal<ReadScope> CURRENT = new ThreadLocal<>();
    private static final ExecutorService CLOSER = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "FILNIOReadCancel");
        thread.setDaemon(true);
        return thread;
    });
    private final Set<Job> jobs = new HashSet<>();
    private final Set<Resource> resources = new HashSet<>();
    private final Set<ReadScope> children = new HashSet<>();
    private volatile boolean cancelled;
    private final ReadScope parent;

    ReadScope() { parent = null; }
    private ReadScope(ReadScope parent) { this.parent = parent; }
    static ReadScope current() { return CURRENT.get(); }
    static void closeLater(AutoCloseable resource) {
        if (resource != null) CLOSER.execute(() -> { try { resource.close(); } catch (Exception ignored) { } });
    }
    <T> T call(java.util.concurrent.Callable<T> action) throws Exception {
        ReadScope previous = CURRENT.get();
        CURRENT.set(this);
        try { checkCurrent(); return action.call(); }
        finally { if (previous == null) CURRENT.remove(); else CURRENT.set(previous); }
    }
    boolean isCancelled() { return cancelled || (parent != null && parent.isCancelled()); }
    static void checkCurrent() throws InterruptedIOException {
        ReadScope scope = CURRENT.get();
        if (Thread.currentThread().isInterrupted() || (scope != null && scope.isCancelled()))
            throw new InterruptedIOException("Read cancelled");
    }

    synchronized ReadScope child() {
        ReadScope child = new ReadScope(this);
        if (isCancelled()) child.cancelled = true;
        else children.add(child);
        return child;
    }

    boolean execute(ExecutorService executor, Runnable runnable) {
        Job job = new Job(executor, runnable);
        synchronized (this) {
            if (isCancelled()) return false;
            jobs.add(job);
        }
        try { executor.execute(job); return true; }
        catch (RejectedExecutionException rejected) { job.cancel(false); return false; }
    }

    Resource track(AutoCloseable closeable) throws InterruptedIOException {
        Resource resource = new Resource(closeable);
        synchronized (this) {
            if (!isCancelled()) { resources.add(resource); return resource; }
        }
        CLOSER.execute(resource::close);
        throw new InterruptedIOException("Read cancelled");
    }

    void cancel() {
        ArrayList<Job> pending;
        ArrayList<Resource> open;
        ArrayList<ReadScope> descendants;
        synchronized (this) {
            if (cancelled) return;
            cancelled = true;
            pending = new ArrayList<>(jobs);
            open = new ArrayList<>(resources);
            descendants = new ArrayList<>(children);
            children.clear();
        }
        for (ReadScope child : descendants) child.cancel();
        for (Job job : pending) {
            job.cancel(true);
            if (job.executor instanceof ThreadPoolExecutor)
                ((ThreadPoolExecutor) job.executor).remove(job);
        }
        // Protocol shutdown and Binder cancellation can block: never do either on the UI thread.
        for (Resource resource : open) CLOSER.execute(resource::close);
        if (parent != null) synchronized (parent) { parent.children.remove(this); }
    }

    final class Resource implements AutoCloseable {
        private AutoCloseable closeable;
        Resource(AutoCloseable closeable) { this.closeable = closeable; }
        void release() {
            synchronized (this) { closeable = null; }
            synchronized (ReadScope.this) { resources.remove(this); }
        }
        @Override public void close() {
            AutoCloseable closing;
            synchronized (this) { closing = closeable; closeable = null; }
            synchronized (ReadScope.this) { resources.remove(this); }
            if (closing != null) try { closing.close(); } catch (Exception ignored) { }
        }
    }

    private final class Job extends FutureTask<Void> {
        final ExecutorService executor;
        Job(ExecutorService executor, Runnable runnable) {
            super(() -> {
                ReadScope previous = CURRENT.get();
                CURRENT.set(ReadScope.this);
                try { if (!ReadScope.this.isCancelled()) runnable.run(); }
                finally { if (previous == null) CURRENT.remove(); else CURRENT.set(previous); }
                return null;
            });
            this.executor = executor;
        }
        @Override protected void done() { synchronized (ReadScope.this) { jobs.remove(this); } }
    }
}
