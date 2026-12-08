package org.overengineer.fastcraftbook.index;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The sequence of the provisional index's hint: waiting, checking, gone; and nothing for a normal index. */
class ProvisionalPhaseTest {
    @Test
    void aNormalIndexHasNoHint() {
        assertEquals(ProvisionalPhase.NONE, ProvisionalPhase.of(false, null));
        assertEquals(ProvisionalPhase.NONE, ProvisionalPhase.of(false, BuildProgress.Kind.VERIFY));
        assertEquals(ProvisionalPhase.NONE, ProvisionalPhase.of(false, BuildProgress.Kind.LOAD));
    }

    @Test
    void waitingThenCheckingThenGone() {
        // the viewer is not ready: nothing runs
        assertEquals(ProvisionalPhase.WAITING, ProvisionalPhase.of(true, null));
        // the build from the viewer runs (with a file or without)
        assertEquals(ProvisionalPhase.CHECKING, ProvisionalPhase.of(true, BuildProgress.Kind.LOAD));
        assertEquals(ProvisionalPhase.CHECKING, ProvisionalPhase.of(true, BuildProgress.Kind.BUILD));
        // the build published: the index is not provisional any more; its background check has its own hint
        assertEquals(ProvisionalPhase.NONE, ProvisionalPhase.of(false, BuildProgress.Kind.VERIFY));
        assertEquals(ProvisionalPhase.NONE, ProvisionalPhase.of(true, BuildProgress.Kind.VERIFY));
        // an aborted build (reset): not provisional, nothing runs
        assertEquals(ProvisionalPhase.NONE, ProvisionalPhase.of(false, null));
    }
}
