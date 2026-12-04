package org.overengineer.fastcraftbook;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.overengineer.fastcraftbook.platform.Platform;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Paths in warnings go into public bug reports: they must not carry the user name of the account. */
class DiagnosticsPathTest {
    @TempDir
    Path game;

    @BeforeEach
    void install() {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getName().equals("gameDir")) {
                return game;
            }
            throw new UnsupportedOperationException(method.getName());
        };
        Platform.set((Platform) Proxy.newProxyInstance(Platform.class.getClassLoader(), new Class<?>[]{Platform.class}, handler));
    }

    @AfterEach
    void forget() {
        Platform.set(null);
    }

    @Test
    void aPathInsideTheGameDirectoryIsRelative() {
        assertEquals("logs/fastcraftbook-debug.log", Diagnostics.path(game.resolve("logs").resolve("fastcraftbook-debug.log")));
        assertEquals("config/fastcraftbook-state.json", Diagnostics.path(game.resolve("config/fastcraftbook-state.json")));
    }

    @Test
    void aPathOutsideTheGameDirectoryIsTheFileNameOnly() {
        Path outside = game.resolveSibling("elsewhere-" + System.nanoTime()).resolve("state.json");
        assertEquals("state.json", Diagnostics.path(outside));
    }

    @Test
    void anExceptionMessageLosesTheGameDirectoryAndTheHome() {
        String text = "Could not read " + game.resolve("x.json") + " and " + System.getProperty("user.home") + "/y";
        String scrubbed = Diagnostics.scrub(text);
        assertFalse(scrubbed.contains(game.toString()), scrubbed);
        assertFalse(scrubbed.contains(System.getProperty("user.home")), scrubbed);
        assertTrue(scrubbed.contains("<game dir>") && scrubbed.contains("<home>"), scrubbed);
    }
}
