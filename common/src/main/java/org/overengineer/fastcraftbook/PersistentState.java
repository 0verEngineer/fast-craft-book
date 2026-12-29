package org.overengineer.fastcraftbook;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.overengineer.fastcraftbook.platform.Platform;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Small JSON file for UI state that is not configuration: whether the book is open, the last
 * position per station (saveRecipeBookPosition) and the favorite items.
 * Stored in {@code config/fastcraftbook-state.json}. Written on change, read once.
 */
public final class PersistentState {
    public static final class Position {
        public String tab = "";
        public int page;
        public int category = -1;
    }

    /** The layout of the panel remembered for one screen type: the config's panel values (side, distances, columns). */
    public static final class Layout {
        public boolean left = true;
        public int offsetSide;
        public int offsetTop;
        public int offsetBottom;
        public int columns = 5;
        /** Height of the screen the distances were set on, in GUI pixels; 0: unknown (written by a version before 0.2.27). */
        public int refHeight;
        /** Room beside the container on that screen ({@link org.overengineer.fastcraftbook.ui.PanelLayout#room}); 0: unknown. */
        public int refRoom;
    }

    /** Layouts remembered at most (oldest first out). */
    public static final int MAX_LAYOUTS = 64;

    public static final class Data {
        /**
         * Per screen type ({@link org.overengineer.fastcraftbook.query.StationResolver#screenKey}) the panel layout the
         * player gave it with the move and size buttons; a screen type without an entry uses the config's panel values.
         */
        public Map<String, Layout> layouts = new java.util.LinkedHashMap<>();
        /**
         * The config's panel values as the book last wrote them, with the screen size they belong to (the config has no
         * place for it). Counts only while the config still has exactly these values.
         */
        public Layout defaultRef;
        public boolean open = true;
        public Map<String, Position> positions = new HashMap<>();
        /** Favorite items ("minecraft:stick"); older versions stored pinned recipes ("category|id") here. */
        public Set<String> pins = new LinkedHashSet<>();
        /** brbe behaviour: pinyin search is switched on the first time a zh_* language is used. */
        public boolean pinyinDefaulted;

        /** A hand-edited or damaged file can hold nulls (Gson keeps them): drop them, or opening a screen throws. */
        void sanitize() {
            positions.values().removeIf(java.util.Objects::isNull);
            positions.values().forEach(p -> {
                if (p.tab == null) p.tab = "";
            });
            pins.removeIf(java.util.Objects::isNull);
            if (layouts == null) {
                layouts = new java.util.LinkedHashMap<>();
            }
            layouts.values().removeIf(java.util.Objects::isNull);
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Data data;

    private PersistentState() {
    }

    private static Path file() {
        return Platform.get().configDir().resolve("fastcraftbook-state.json");
    }

    /** Remembers {@code layout} for {@code key} as the newest entry; the oldest ones beyond {@link #MAX_LAYOUTS} go. */
    public static void putLayout(String key, Layout layout) {
        Map<String, Layout> layouts = get().layouts;
        layouts.remove(key);
        layouts.put(key, layout);
        while (layouts.size() > MAX_LAYOUTS) {
            layouts.remove(layouts.keySet().iterator().next());
        }
    }

    public static Data get() {
        if (data == null) {
            data = load();
        }
        return data;
    }

    private static Data load() {
        Path f = file();
        if (Files.isRegularFile(f)) {
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                Data d = GSON.fromJson(r, Data.class);
                if (d != null) {
                    if (d.positions == null) d.positions = new HashMap<>();
                    if (d.pins == null) d.pins = new LinkedHashSet<>();
                    d.sanitize();
                    return d;
                }
            } catch (IOException | RuntimeException e) {
                Diagnostics.warn("Could not read {}, starting fresh", Diagnostics.path(f), e);
            }
        }
        return new Data();
    }

    public static void save() {
        if (data == null) {
            return;
        }
        Path f = file();
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(data, w);
            }
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Diagnostics.warn("Could not write {}", Diagnostics.path(f), e);
        }
    }
}
