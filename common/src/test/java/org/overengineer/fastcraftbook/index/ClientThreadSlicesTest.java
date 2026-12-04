package org.overengineer.fastcraftbook.index;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ClientThreadSlicesTest {

    @Test
    void aStepRunsOncePerTickUntilItIsDone() throws Exception {
        ClientThreadSlices slices = new ClientThreadSlices();
        AtomicInteger calls = new AtomicInteger();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> result = pool.submit(() -> slices.run(() -> calls.incrementAndGet() >= 3, () -> false));
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!result.isDone() && System.nanoTime() < end) {
                slices.tick();
                Thread.sleep(1);
            }
            assertTrue(result.get(1, TimeUnit.SECONDS));
            assertEquals(3, calls.get());
            slices.tick();
            assertEquals(3, calls.get(), "nothing is left to run");
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * Build A waits, build B starts before A's cancellation is noticed. A's cleanup must not take B's
     * work away (B waited forever), and B's work must not be run for A.
     */
    @Test
    void anOlderBuildNeitherClearsNorRunsANewerBuildsWork() throws Exception {
        ClientThreadSlices slices = new ClientThreadSlices();
        AtomicBoolean aCancelled = new AtomicBoolean();
        AtomicInteger aSteps = new AtomicInteger();
        AtomicInteger bSteps = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> a = pool.submit(() -> slices.run(() -> {
                aSteps.incrementAndGet();
                return false;
            }, aCancelled::get));
            Thread.sleep(50);
            Future<Boolean> b = pool.submit(() -> slices.run(() -> bSteps.incrementAndGet() >= 2, () -> false));
            Thread.sleep(50);
            aCancelled.set(true); // A notices at its next 100 ms timeout and cleans up
            assertFalse(a.get(5, TimeUnit.SECONDS), "a cancelled build reports false");
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!b.isDone() && System.nanoTime() < end) {
                slices.tick();
                Thread.sleep(1);
            }
            assertTrue(b.isDone(), "B's work survived A's cleanup");
            assertTrue(b.get());
            assertEquals(0, aSteps.get(), "A's step was replaced before any tick");
            assertEquals(2, bSteps.get());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aThrowingStepFailsItsOwnBuildOnly() throws Exception {
        ClientThreadSlices slices = new ClientThreadSlices();
        CountDownLatch started = new CountDownLatch(1);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> f = pool.submit(() -> {
                started.countDown();
                return slices.run(() -> {
                    throw new IllegalArgumentException("boom");
                }, () -> false);
            });
            started.await();
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!f.isDone() && System.nanoTime() < end) {
                slices.tick();
                Thread.sleep(1);
            }
            var e = assertThrows(java.util.concurrent.ExecutionException.class, () -> f.get(1, TimeUnit.SECONDS));
            assertInstanceOf(IllegalStateException.class, e.getCause());
        } finally {
            pool.shutdownNow();
        }
    }
}
