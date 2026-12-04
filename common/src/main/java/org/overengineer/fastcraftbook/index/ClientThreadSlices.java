package org.overengineer.fastcraftbook.index;

import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * Work the index thread hands to the client thread, one slice per tick: the index thread calls
 * {@link #run} and waits, the client thread calls {@link #tick} until the step reports that it is
 * finished. Headless.
 *
 * <p>The step and the future it completes are one immutable {@link Sliced}, swapped atomically: two
 * builds that overlap (a rebuild starting while the previous one still waits for its cancellation)
 * never see or clear each other's work. The newer build replaces the older one's work, which is
 * cancelled anyway.
 */
public final class ClientThreadSlices {
    private record Sliced(BooleanSupplier step, CompletableFuture<Boolean> done) {
    }

    private final AtomicReference<@Nullable Sliced> current = new AtomicReference<>();

    /**
     * Index thread: runs {@code step} once per client tick until it returns true and waits for
     * that. False if the build was cancelled (viewer restart, disconnect) meanwhile.
     */
    public boolean run(BooleanSupplier step, BooleanSupplier cancelled) {
        Sliced mine = new Sliced(step, new CompletableFuture<>());
        current.set(mine);
        try {
            while (true) {
                try {
                    return mine.done().get(100, TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    if (cancelled.getAsBoolean()) {
                        return false;
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException e) {
            // recipes that throw are skipped inside the step; this is a bug in the loop itself
            throw new IllegalStateException("Reading recipes on the client thread failed", e.getCause());
        } finally {
            current.compareAndSet(mine, null); // not a newer build's work
        }
    }

    /** Client thread, once per tick: one slice of the pending work, if there is any. */
    public void tick() {
        Sliced work = current.get();
        if (work == null || work.done().isDone()) {
            return;
        }
        try {
            if (work.step().getAsBoolean()) {
                current.compareAndSet(work, null);
                work.done().complete(true);
            }
        } catch (Throwable t) {
            current.compareAndSet(work, null);
            work.done().completeExceptionally(t);
        }
    }
}
