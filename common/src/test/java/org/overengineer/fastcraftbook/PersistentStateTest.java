package org.overengineer.fastcraftbook;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.overengineer.fastcraftbook.platform.Platform;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The small state file: defaults, a damaged file, nulls inside a valid one, and the write/read round trip. */
class PersistentStateTest {
    @TempDir
    Path dir;

    @BeforeEach
    void install() throws ReflectiveOperationException {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getName().equals("configDir") || method.getName().equals("gameDir")) {
                return dir;
            }
            if (method.getName().equals("loader")) {
                return "test";
            }
            throw new UnsupportedOperationException(method.getName());
        };
        Platform.set((Platform) Proxy.newProxyInstance(Platform.class.getClassLoader(), new Class<?>[]{Platform.class}, handler));
        reset();
    }

    @AfterEach
    void forget() throws ReflectiveOperationException {
        reset();
        Platform.set(null); // headless tests run without a platform
    }

    /** The file is read once per game start: a test starts every case from a state that has not read it yet. */
    private static void reset() throws ReflectiveOperationException {
        Field f = PersistentState.class.getDeclaredField("data");
        f.setAccessible(true);
        f.set(null, null);
    }

    private Path file() {
        return dir.resolve("fastcraftbook-state.json");
    }

    @Test
    void withoutAFileTheBookStartsOpenWithNothingRemembered() {
        PersistentState.Data d = PersistentState.get();
        assertTrue(d.open);
        assertTrue(d.positions.isEmpty());
        assertTrue(d.pins.isEmpty());
        assertFalse(d.pinyinDefaulted);
    }

    @Test
    void whatWasSavedIsReadBack() throws IOException, ReflectiveOperationException {
        PersistentState.Data d = PersistentState.get();
        d.open = false;
        d.pins.add("minecraft:stick");
        PersistentState.Position p = new PersistentState.Position();
        p.tab = "minecraft:building_blocks";
        p.page = 3;
        p.category = 2;
        d.positions.put("minecraft:crafting", p);
        PersistentState.save();
        assertTrue(Files.isRegularFile(file()));
        assertFalse(Files.exists(dir.resolve("fastcraftbook-state.json.tmp")), "the temporary file is gone");

        reset();
        PersistentState.Data back = PersistentState.get();
        assertFalse(back.open);
        assertTrue(back.pins.contains("minecraft:stick"));
        PersistentState.Position q = back.positions.get("minecraft:crafting");
        assertNotNull(q);
        assertEquals("minecraft:building_blocks", q.tab);
        assertEquals(3, q.page);
        assertEquals(2, q.category);
    }

    @Test
    void nullsInAValidFileAreDropped() throws IOException {
        Files.writeString(file(), "{\"open\":true,\"positions\":{\"a\":null,\"b\":{\"page\":4}},\"pins\":[null,\"minecraft:stick\"]}",
                StandardCharsets.UTF_8);
        PersistentState.Data d = PersistentState.get();
        assertFalse(d.positions.containsKey("a"));
        assertEquals("", d.positions.get("b").tab, "a missing tab is the empty one");
        assertEquals(4, d.positions.get("b").page);
        assertEquals(1, d.pins.size());
        assertTrue(d.pins.contains("minecraft:stick"));
    }

    @Test
    void missingCollectionsBecomeEmptyOnes() throws IOException {
        Files.writeString(file(), "{\"open\":false,\"positions\":null,\"pins\":null}", StandardCharsets.UTF_8);
        PersistentState.Data d = PersistentState.get();
        assertFalse(d.open);
        assertNotNull(d.positions);
        assertNotNull(d.pins);
    }

    @Test
    void aDamagedFileStartsFresh() throws IOException {
        Files.writeString(file(), "{\"open\": tru", StandardCharsets.UTF_8);
        PersistentState.Data d = PersistentState.get();
        assertTrue(d.open, "the defaults");
        assertTrue(d.pins.isEmpty());
    }

    @Test
    void anEmptyFileStartsFresh() throws IOException {
        Files.writeString(file(), "", StandardCharsets.UTF_8);
        assertTrue(PersistentState.get().open);
    }

    /** 0.2.21 remembered the stations of the screens in the file; 0.2.22 does not, an old file must still load and lose them. */
    @Test
    void anEntryOfTheRemovedStationsIsIgnoredAndDroppedAtTheNextWrite() throws IOException {
        Files.writeString(file(), "{\"open\":false,\"pins\":[\"minecraft:stick\"],\"stations\":{\"a.B|minecraft:crafting\":"
                + "{\"categories\":[\"minecraft:crafting\"],\"small\":false,\"transfer\":true}},"
                + "\"layouts\":{\"k\":{\"left\":false,\"columns\":7}}}", StandardCharsets.UTF_8);
        PersistentState.Data d = PersistentState.get();
        assertFalse(d.open);
        assertTrue(d.pins.contains("minecraft:stick"));
        assertEquals(7, d.layouts.get("k").columns);
        PersistentState.save();
        assertFalse(Files.readString(file(), StandardCharsets.UTF_8).contains("stations"));
    }

    @Test
    void saveWithoutStateWritesNothing() {
        PersistentState.save();
        assertFalse(Files.exists(file()), "nothing was read or changed: no file");
    }
}
