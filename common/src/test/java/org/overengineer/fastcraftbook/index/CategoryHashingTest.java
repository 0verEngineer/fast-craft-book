package org.overengineer.fastcraftbook.index;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.ToLongFunction;

import static org.junit.jupiter.api.Assertions.*;

class CategoryHashingTest {
    /** A recipe: a name (null: unnamed), a content value (null: only the name counts) and a class name. */
    private record Rec(String key, Long content, String cls) {
    }

    private static final class Fake implements CategoryHashing.Source<Rec> {
        final List<String> uids = new ArrayList<>();
        final List<List<Rec>> recipes = new ArrayList<>();

        Fake add(String uid, List<Rec> list) {
            uids.add(uid);
            recipes.add(list);
            return this;
        }

        @Override
        public int categories() {
            return uids.size();
        }

        @Override
        public String uid(int c) {
            return uids.get(c);
        }

        @Override
        public int count(int c) {
            return recipes.get(c).size();
        }

        @Override
        public String key(int c, int pos) {
            return recipes.get(c).get(pos).key();
        }

        @Override
        public Rec content(int c, int pos) {
            return recipes.get(c).get(pos).content() == null ? null : recipes.get(c).get(pos);
        }

        @Override
        public String unnamed(int c, int pos) {
            return recipes.get(c).get(pos).cls();
        }
    }

    private static final ToLongFunction<Rec> CONTENT = r -> CategoryHashes.mix(r.content() * 31 + 7);

    private static Fake sample(long seed, int categories, int perCategory) {
        Random rnd = new Random(seed);
        Fake f = new Fake();
        for (int c = 0; c < categories; c++) {
            List<Rec> list = new ArrayList<>();
            int n = rnd.nextInt(perCategory + 1);
            for (int i = 0; i < n; i++) {
                int kind = rnd.nextInt(10);
                String key = kind == 0 ? null : "mod:cat" + c + "/recipe" + i;
                Long content = kind <= 1 ? null : (long) rnd.nextInt(1000);
                list.add(new Rec(key, content, "mod.Class" + rnd.nextInt(5)));
            }
            f.add("mod:cat" + c, list);
        }
        return f;
    }

    /** What the snapshots did before the hashing was spread over threads: one loop, the builder directly. */
    private static CategoryHashes reference(Fake f) {
        CategoryHashes.Builder b = new CategoryHashes.Builder();
        for (int c = 0; c < f.categories(); c++) {
            b.begin(f.uid(c), f.count(c));
            for (int pos = 0; pos < f.count(c); pos++) {
                String key = f.key(c, pos);
                long element;
                if (key != null) {
                    element = CategoryHashes.hash(key);
                    Rec r = f.content(c, pos);
                    if (r != null) {
                        element = element * 31 + CONTENT.applyAsLong(r);
                    }
                } else {
                    element = CategoryHashes.hash("#" + pos + ":" + f.unnamed(c, pos));
                }
                b.recipe(pos, key, element);
            }
            b.end();
        }
        return b.build();
    }

    private static void assertHashesEqual(CategoryHashes expected, CategoryHashes actual) {
        assertEquals(expected.size(), actual.size());
        for (int c = 0; c < expected.size(); c++) {
            assertEquals(expected.uid(c), actual.uid(c));
            assertEquals(expected.hashA(c), actual.hashA(c), "hashA of " + expected.uid(c));
            assertEquals(expected.hashB(c), actual.hashB(c), "hashB of " + expected.uid(c));
            assertEquals(expected.count(c), actual.count(c));
            assertArrayEquals(expected.keys(c), actual.keys(c));
        }
    }

    private static CategoryHashing.Options threads(int n) {
        return new CategoryHashing.Options(n, Set.of(), () -> false);
    }

    @Test
    void parallelAndSerialGiveTheHashOfTheOldSerialLoop() {
        for (long seed = 1; seed <= 5; seed++) {
            Fake f = sample(seed, 60, 400);
            CategoryHashes expected = reference(f);
            for (int t : new int[]{1, 2, 4, 16}) {
                CategoryHashing.Result r = CategoryHashing.compute(f, CONTENT, threads(t));
                assertNotNull(r);
                assertEquals(0, r.failed());
                assertHashesEqual(expected, r.hashes());
            }
        }
    }

    @Test
    void theHashStaysOrderIndependent() {
        Fake f = sample(42, 30, 300);
        CategoryHashes base = CategoryHashing.compute(f, CONTENT, threads(4)).hashes();
        // recipes of every category and the categories themselves in another order
        Random rnd = new Random(7);
        Fake shuffled = new Fake();
        List<Integer> order = new ArrayList<>();
        for (int c = 0; c < f.categories(); c++) {
            order.add(c);
        }
        Collections.shuffle(order, rnd);
        for (int c : order) {
            List<Rec> list = new ArrayList<>(f.recipes.get(c));
            // unnamed recipes depend on their position by design: only named ones are shuffled here
            List<Rec> named = new ArrayList<>(list.stream().filter(r -> r.key() != null).toList());
            Collections.shuffle(named, rnd);
            List<Rec> out = new ArrayList<>();
            int ni = 0;
            for (Rec r : list) {
                out.add(r.key() == null ? r : named.get(ni++));
            }
            shuffled.add(f.uid(c), out);
        }
        CategoryHashes other = CategoryHashing.compute(shuffled, CONTENT, threads(3)).hashes();
        Map<String, Integer> where = new HashMap<>();
        for (int c = 0; c < other.size(); c++) {
            where.put(other.uid(c), c);
        }
        for (int c = 0; c < base.size(); c++) {
            int o = where.get(base.uid(c));
            boolean hasUnnamed = f.recipes.get(c).stream().anyMatch(r -> r.key() == null);
            if (!hasUnnamed) {
                assertEquals(base.hashA(c), other.hashA(o), base.uid(c));
                assertEquals(base.hashB(c), other.hashB(o), base.uid(c));
            }
            assertEquals(base.count(c), other.count(o));
        }
    }

    @Test
    void aChangedContentChangesOnlyItsCategory() {
        Fake f = sample(3, 20, 100);
        CategoryHashes before = CategoryHashing.compute(f, CONTENT, threads(4)).hashes();
        int changed = -1;
        for (int c = 0; c < f.categories() && changed < 0; c++) {
            List<Rec> list = f.recipes.get(c);
            for (int i = 0; i < list.size(); i++) {
                Rec r = list.get(i);
                if (r.key() != null && r.content() != null) {
                    list.set(i, new Rec(r.key(), r.content() + 1, r.cls()));
                    changed = c;
                    break;
                }
            }
        }
        assertTrue(changed >= 0);
        CategoryHashes after = CategoryHashing.compute(f, CONTENT, threads(4)).hashes();
        for (int c = 0; c < f.categories(); c++) {
            assertEquals(c != changed, before.hashA(c) == after.hashA(c) && before.hashB(c) == after.hashB(c),
                    "category " + c);
        }
    }

    @Test
    void aRecipeThatThrowsIsCountedAndTheRestIsUnharmed() {
        Fake f = sample(11, 40, 200);
        ToLongFunction<Rec> throwing = r -> {
            if (r.content() % 17 == 0) {
                throw new IllegalStateException("tag can't be dereferenced");
            }
            return CONTENT.applyAsLong(r);
        };
        CategoryHashing.Result serial = CategoryHashing.compute(f, throwing, threads(1));
        CategoryHashing.Result parallel = CategoryHashing.compute(f, throwing, threads(4));
        assertTrue(serial.failed() > 0);
        assertEquals(serial.failed(), parallel.failed());
        assertHashesEqual(serial.hashes(), parallel.hashes());
        // the others still hash as usual: a category without a throwing recipe has its normal hash
        CategoryHashes normal = CategoryHashing.compute(f, CONTENT, threads(4)).hashes();
        int same = 0;
        for (int c = 0; c < normal.size(); c++) {
            if (normal.hashA(c) == parallel.hashes().hashA(c)) {
                same++;
            }
        }
        assertTrue(same > 0 && same < normal.size());
    }

    @Test
    void anErrorOnAWorkerIsRethrownAfterAllWorkersAreDone() {
        Fake f = sample(5, 40, 200);
        ToLongFunction<Rec> broken = r -> {
            if (r.content() == 3) {
                throw new StackOverflowError("deep");
            }
            return CONTENT.applyAsLong(r);
        };
        assertThrows(StackOverflowError.class, () -> CategoryHashing.compute(f, broken, threads(4)));
        assertNoWorkersLeft();
    }

    @Test
    void serialCategoriesAreOnlyHashedOnTheCallingThread() {
        Fake f = sample(9, 20, 300);
        Set<String> serial = Set.of("mod:cat3", "mod:cat4", "mod:cat11");
        Map<String, Set<Thread>> threadsOf = new ConcurrentHashMap<>();
        ToLongFunction<Rec> spy = r -> {
            String uid = r.key() == null ? "?" : r.key().substring(0, r.key().indexOf('/'));
            threadsOf.computeIfAbsent(uid, k -> ConcurrentHashMap.newKeySet()).add(Thread.currentThread());
            return CONTENT.applyAsLong(r);
        };
        CategoryHashing.Result r = CategoryHashing.compute(f, spy, new CategoryHashing.Options(4, serial, () -> false));
        assertNotNull(r);
        assertHashesEqual(reference(f), r.hashes());
        for (String uid : serial) {
            Set<Thread> used = threadsOf.get(uid);
            if (used != null) {
                assertEquals(Set.of(Thread.currentThread()), used, uid);
            }
        }
        Set<Thread> all = new HashSet<>();
        threadsOf.values().forEach(all::addAll);
        assertTrue(all.size() > 1, "the other categories were spread over several threads");
    }

    @Test
    void atMostFourThreadsWorkAndTheyAreDaemonsThatAreGoneAfterwards() {
        Fake f = sample(2, 50, 400);
        Set<Thread> seen = ConcurrentHashMap.newKeySet();
        List<Boolean> daemon = Collections.synchronizedList(new ArrayList<>());
        ToLongFunction<Rec> spy = r -> {
            if (seen.add(Thread.currentThread())) {
                daemon.add(Thread.currentThread().isDaemon());
            }
            Thread.yield();
            return CONTENT.applyAsLong(r);
        };
        CategoryHashing.compute(f, spy, threads(64));
        assertTrue(seen.size() <= CategoryHashing.MAX_THREADS, "threads used: " + seen.size());
        for (Thread t : seen) {
            if (t != Thread.currentThread()) {
                assertTrue(t.isDaemon());
                assertTrue(t.getName().startsWith("FastCraftBook-Hash-"));
            }
        }
        assertNoWorkersLeft();
        assertTrue(CategoryHashing.defaultThreads() >= 1 && CategoryHashing.defaultThreads() <= 4);
    }

    @Test
    void cancellingGivesNullAndLeavesNoWorker() {
        Fake f = sample(8, 50, 400);
        AtomicBoolean cancelled = new AtomicBoolean();
        int[] calls = {0};
        ToLongFunction<Rec> cancelling = r -> {
            if (++calls[0] > 50) {
                cancelled.set(true);
            }
            return CONTENT.applyAsLong(r);
        };
        assertNull(CategoryHashing.compute(f, cancelling, new CategoryHashing.Options(1, Set.of(), cancelled::get)));
        cancelled.set(false);
        calls[0] = Integer.MIN_VALUE;
        ToLongFunction<Rec> late = r -> {
            cancelled.set(true);
            return CONTENT.applyAsLong(r);
        };
        assertNull(CategoryHashing.compute(f, late, new CategoryHashing.Options(4, Set.of(), cancelled::get)));
        assertNoWorkersLeft();
        // cancelled before the first category
        assertNull(CategoryHashing.compute(f, CONTENT, new CategoryHashing.Options(4, Set.of(), () -> true)));
    }

    @Test
    void emptySnapshotsAndCategoriesWork() {
        assertEquals(0, CategoryHashing.compute(new Fake(), CONTENT, threads(4)).hashes().size());
        Fake f = new Fake().add("a:b", List.of()).add("a:c", List.of(new Rec("a:c/x", null, "X")));
        assertHashesEqual(reference(f), CategoryHashing.compute(f, CONTENT, threads(4)).hashes());
    }

    private static void assertNoWorkersLeft() {
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            assertFalse(t.getName().startsWith("FastCraftBook-Hash-") && t.isAlive(), "left behind: " + t.getName());
        }
    }
}
