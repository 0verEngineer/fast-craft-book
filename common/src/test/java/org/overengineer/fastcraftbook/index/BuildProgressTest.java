package org.overengineer.fastcraftbook.index;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildProgressTest {
    @Test
    void neverGoesBackAndEndsAtOneHundredOnlyWhenFinished() {
        BuildProgress p = new BuildProgress(BuildProgress.Kind.BUILD);
        int last = 0;
        double[] steps = {0.05, 0.02, 0.1, 0.1, 0.5, 0.3, 0.9, 1.0, 2.0};
        for (double s : steps) {
            p.advance(s);
            assertTrue(p.percent() >= last, "at " + s);
            last = p.percent();
        }
        assertEquals(99, p.percent(), "everything done is still 99 % until the build says it is finished");
        p.finish();
        assertEquals(100, p.percent());
    }

    @Test
    void phasesAreWeightedByRecipesNotByCategories() {
        // a huge category and a hundred tiny ones: after the huge one, nearly all of the phase is done
        BuildProgress p = new BuildProgress(BuildProgress.Kind.BUILD);
        BuildProgress.Phase extract = p.phase(0.5, 1.0, 100_000 + 100);
        extract.add(100_000);
        assertTrue(p.percent() >= 99, "after the big category: " + p.percent());
        for (int i = 0; i < 100; i++) {
            extract.add(1);
        }
        assertEquals(99, p.percent());
    }

    @Test
    void movesSteadilyThroughALongCategory() {
        BuildProgress p = new BuildProgress(BuildProgress.Kind.BUILD);
        BuildProgress.Phase extract = p.phase(0.5, 1.0, 40_000);
        int distinct = 0;
        int last = -1;
        for (int i = 0; i < 40_000; i++) {
            extract.add(1);
            if (p.percent() != last) {
                distinct++;
                last = p.percent();
            }
        }
        assertTrue(distinct >= 45, "a category of 40,000 recipes moves the number " + distinct + " times");
    }

    @Test
    void aSwitchFromLoadToBuildKeepsTheNumber() {
        BuildProgress p = new BuildProgress(BuildProgress.Kind.LOAD);
        p.advance(BuildProgress.BUILD_PHASES[0]);
        int before = p.percent();
        p.kind(BuildProgress.Kind.BUILD);
        p.advance(0.02);
        assertEquals(BuildProgress.Kind.BUILD, p.kind());
        assertEquals(before, p.percent());
        BuildProgress.Phase hash = p.phase(BuildProgress.BUILD_PHASES[0], BuildProgress.BUILD_PHASES[1], 1);
        hash.part(0.5);
        assertTrue(p.percent() > before);
    }

    @Test
    void partsFromSeveralThreadsStayMonotone() throws Exception {
        BuildProgress p = new BuildProgress(BuildProgress.Kind.BUILD);
        BuildProgress.Phase ph = p.phase(0.1, 0.5, 1);
        Thread[] ts = new Thread[4];
        for (int t = 0; t < ts.length; t++) {
            final int off = t;
            ts[t] = new Thread(() -> {
                for (int i = 0; i < 1000; i++) {
                    ph.part((i * 4 + off) / 4000.0);
                }
            });
            ts[t].start();
        }
        for (Thread t : ts) {
            t.join();
        }
        assertEquals(50, p.percent(), "the highest value wins: 0.1 + 0.4 * 0.9998 rounds to 50");
    }
}
