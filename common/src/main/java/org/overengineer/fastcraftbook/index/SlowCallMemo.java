package org.overengineer.fastcraftbook.index;

import java.util.IdentityHashMap;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * A memo for calls that are usually fast and rarely very slow: keys are compared by identity, only the
 * result of a first call that took at least {@code slowNanos} is remembered, every other call is simply made
 * again. The common case costs two clock reads and one lock-free map read, memory stays small. Safe to use
 * from several threads: reads never lock, a write copies the (small) map. Headless.
 */
public final class SlowCallMemo<K, V> {
    private final long slowNanos;
    private final int maxEntries;
    private final LongSupplier clock;
    private final IdentityHashMap<K, V> none = new IdentityHashMap<>();
    private volatile IdentityHashMap<K, V> slow = none;

    public SlowCallMemo(long slowNanos, int maxEntries) {
        this(slowNanos, maxEntries, System::nanoTime);
    }

    public SlowCallMemo(long slowNanos, int maxEntries, LongSupplier clock) {
        this.slowNanos = slowNanos;
        this.maxEntries = maxEntries;
        this.clock = clock;
    }

    /** The remembered value of {@code key}, else {@code loader}'s (remembered if that call was slow). */
    public V get(K key, Function<K, V> loader) {
        IdentityHashMap<K, V> m = slow;
        if (!m.isEmpty()) {
            V hit = m.get(key);
            if (hit != null) {
                return hit;
            }
        }
        long t0 = clock.getAsLong();
        V value = loader.apply(key);
        if (value != null && clock.getAsLong() - t0 >= slowNanos) {
            remember(key, value);
        }
        return value;
    }

    private synchronized void remember(K key, V value) {
        IdentityHashMap<K, V> m = slow;
        if (m.size() >= maxEntries || m.containsKey(key)) {
            return;
        }
        IdentityHashMap<K, V> copy = new IdentityHashMap<>(m);
        copy.put(key, value);
        slow = copy;
    }

    public int size() {
        return slow.size();
    }

    /** Drops everything remembered. */
    public void clear() {
        slow = none;
    }
}
