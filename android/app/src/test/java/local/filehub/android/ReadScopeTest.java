package local.filehub.android;

import org.junit.Test;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class ReadScopeTest {
    @Test public void cancellationRemovesQueuedWorkAndInterruptsRunningWork() throws Exception {
        ThreadPoolExecutor executor = (ThreadPoolExecutor) Executors.newFixedThreadPool(1);
        ReadScope scope = new ReadScope();
        CountDownLatch started = new CountDownLatch(1), stopped = new CountDownLatch(1);
        AtomicInteger obsolete = new AtomicInteger();
        try {
            scope.execute(executor, () -> {
                started.countDown();
                try { new CountDownLatch(1).await(); } catch (InterruptedException expected) { stopped.countDown(); }
            });
            assertTrue(started.await(2, TimeUnit.SECONDS));
            for (int i = 0; i < 40; i++) scope.execute(executor, obsolete::incrementAndGet);
            scope.cancel();
            assertTrue(stopped.await(2, TimeUnit.SECONDS));
            assertEquals(0, executor.getQueue().size());
            assertEquals(0, obsolete.get());
            assertFalse(scope.execute(executor, obsolete::incrementAndGet));
        } finally { executor.shutdownNow(); }
    }

    @Test public void cancellationClosesARealSocketAndStopsBytesAtTheSender() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        ReadScope scope = new ReadScope();
        CountDownLatch reading = new CountDownLatch(1), senderStopped = new CountDownLatch(1), receiverStopped = new CountDownLatch(1);
        AtomicInteger bytes = new AtomicInteger();
        try (ServerSocket server = new ServerSocket(0)) {
            executor.execute(() -> {
                try (Socket peer = server.accept()) {
                    byte[] packet = new byte[4096];
                    while (true) { peer.getOutputStream().write(packet); peer.getOutputStream().flush(); bytes.addAndGet(packet.length); Thread.sleep(3); }
                } catch (Exception expected) { senderStopped.countDown(); }
            });
            scope.execute(executor, () -> {
                try (Socket socket = new Socket("127.0.0.1", server.getLocalPort()); ReadScope.Resource resource = scope.track(socket)) {
                    reading.countDown();
                    byte[] packet = new byte[4096];
                    while (socket.getInputStream().read(packet) >= 0) { ReadScope.checkCurrent(); }
                } catch (Exception expected) { receiverStopped.countDown(); }
            });
            assertTrue(reading.await(2, TimeUnit.SECONDS));
            scope.cancel();
            assertTrue(receiverStopped.await(2, TimeUnit.SECONDS));
            assertTrue(senderStopped.await(2, TimeUnit.SECONDS));
            int atStop = bytes.get(); Thread.sleep(40); assertEquals(atStop, bytes.get());
        } finally { executor.shutdownNow(); }
    }

    @Test public void cancelDoesNotWaitForSlowShutdownAndClosesOnlyOnce() throws Exception {
        ReadScope scope = new ReadScope();
        CountDownLatch closing = new CountDownLatch(1), release = new CountDownLatch(1), closed = new CountDownLatch(1);
        AtomicInteger count = new AtomicInteger();
        ReadScope.Resource resource = scope.track(() -> {
            count.incrementAndGet(); closing.countDown();
            release.await(2, TimeUnit.SECONDS); closed.countDown();
        });
        long start = System.nanoTime(); scope.cancel();
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 200);
        try { assertTrue(closing.await(2, TimeUnit.SECONDS)); resource.close(); scope.cancel(); assertEquals(1, count.get()); }
        finally { release.countDown(); }
        assertTrue(closed.await(2, TimeUnit.SECONDS));
    }

    @Test public void lateResourcesAreClosedAndCannotStartAnotherRead() throws Exception {
        ReadScope scope = new ReadScope(); scope.cancel();
        CountDownLatch closed = new CountDownLatch(1);
        try { scope.track(closed::countDown); fail("cancelled read registered a live resource"); }
        catch (java.io.InterruptedIOException expected) { }
        assertTrue(closed.await(2, TimeUnit.SECONDS));
    }

    @Test public void cancellingOneChildPreservesOtherReadAndExplicitTransfer() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        ReadScope parent = new ReadScope(), obsolete = parent.child(), visible = parent.child();
        CountDownLatch visibleRead = new CountDownLatch(1), explicitTransfer = new CountDownLatch(1);
        try {
            obsolete.cancel();
            assertFalse(parent.isCancelled()); assertFalse(visible.isCancelled());
            visible.execute(executor, visibleRead::countDown);
            executor.execute(explicitTransfer::countDown);
            assertTrue(visibleRead.await(2, TimeUnit.SECONDS)); assertTrue(explicitTransfer.await(2, TimeUnit.SECONDS));
            parent.cancel(); assertTrue(visible.isCancelled()); assertTrue(parent.child().isCancelled());
        } finally { executor.shutdownNow(); }
    }

    @Test public void workerContextDoesNotLeakToAnUnrelatedJob() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        ReadScope scope = new ReadScope(); CountDownLatch ran = new CountDownLatch(1);
        try {
            scope.execute(executor, () -> { assertSame(scope, ReadScope.current()); ran.countDown(); });
            assertTrue(ran.await(2, TimeUnit.SECONDS));
            assertNull(executor.submit(ReadScope::current).get(2, TimeUnit.SECONDS));
        } finally { executor.shutdownNow(); }
    }
}
