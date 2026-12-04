package org.overengineer.fastcraftbook.index;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class SlowCallMemoTest {
    /** A clock that advances by the cost the test says the next call takes. */
    private final AtomicLong now = new AtomicLong();

    private SlowCallMemo<Object, String> memo(int max) {
        return new SlowCallMemo<>(1_000, max, now::get);
    }

    @Test
    void aSlowFirstCallIsRememberedAndNotRepeated() {
        SlowCallMemo<Object, String> memo = memo(10);
        Object key = new Object();
        AtomicInteger calls = new AtomicInteger();
        String first = memo.get(key, k -> {
            calls.incrementAndGet();
            now.addAndGet(5_000);
            return "items";
        });
        String second = memo.get(key, k -> {
            calls.incrementAndGet();
            return "other";
        });
        assertEquals("items", first);
        assertSame(first, second);
        assertEquals(1, calls.get());
        assertEquals(1, memo.size());
    }

    @Test
    void aFastCallIsNeverRemembered() {
        SlowCallMemo<Object, String> memo = memo(10);
        Object key = new Object();
        AtomicInteger calls = new AtomicInteger();
        for (int i = 0; i < 3; i++) {
            memo.get(key, k -> {
                calls.incrementAndGet();
                now.addAndGet(999);
                return "x";
            });
        }
        assertEquals(3, calls.get());
        assertEquals(0, memo.size());
    }

    @Test
    void keysAreComparedByIdentity() {
        SlowCallMemo<Object, String> memo = memo(10);
        String a = new String("same");
        String b = new String("same");
        memo.get(a, k -> {
            now.addAndGet(2_000);
            return "a";
        });
        assertEquals("b", memo.get(b, k -> "b"));
        assertEquals("a", memo.get(a, k -> "never"));
    }

    @Test
    void theNumberOfEntriesIsBounded() {
        SlowCallMemo<Object, String> memo = memo(3);
        for (int i = 0; i < 10; i++) {
            memo.get(new Object(), k -> {
                now.addAndGet(2_000);
                return "v";
            });
        }
        assertEquals(3, memo.size());
    }

    @Test
    void clearForgetsEverything() {
        SlowCallMemo<Object, String> memo = memo(10);
        Object key = new Object();
        memo.get(key, k -> {
            now.addAndGet(2_000);
            return "old";
        });
        memo.clear();
        assertEquals(0, memo.size());
        assertEquals("new", memo.get(key, k -> "new"));
    }

    @Test
    void severalThreadsSeeOneValuePerKeyOnceItIsRemembered() throws Exception {
        SlowCallMemo<Object, String> memo = new SlowCallMemo<>(0, 100); // everything counts as slow
        List<Object> keys = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            keys.add(new Object());
        }
        // fill from four threads at once, then every key must give back one stable value
        Thread[] threads = new Thread[4];
        for (int t = 0; t < threads.length; t++) {
            int id = t;
            threads[t] = new Thread(() -> {
                for (Object k : keys) {
                    memo.get(k, x -> "t" + id);
                }
            });
            threads[t].start();
        }
        for (Thread t : threads) {
            t.join();
        }
        assertEquals(50, memo.size());
        for (Object k : keys) {
            String v = memo.get(k, x -> "late");
            assertEquals(v, memo.get(k, x -> "later"));
            assertNotEquals("late", v);
        }
    }
}
