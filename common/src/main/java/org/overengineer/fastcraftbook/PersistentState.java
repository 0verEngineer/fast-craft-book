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

    /** The stations (categories, grid, transfer) a screen type had when it was last opened with an index from the viewer. */
    public static final class Station {
        public java.util.List<String> categories = new java.util.ArrayList<>();
        public boolean small;
        public boolean transfer = true;
    }

    public static final class Data {
        /**
         * Per screen type ({@code menu class|menu type}) the station it had last time: the provisional index, read
         * from the cache file before the recipe viewer is ready, has no handlers to ask, so it takes the stations from here.
         */
        public Map<String, Station> stations = new java.util.LinkedHashMap<>();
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
            if (stations == null) {
                stations = new java.util.LinkedHashMap<>();
            }
            stations.values().removeIf(st -> st == null || st.categories == null);
            stations.values().forEach(st -> st.categories.removeIf(java.util.Objects::isNull));
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Data data;

    private PersistentState() {
    }

    private static Path file() {
        return Platform.get().configDir().resolve("fastcraftbook-state.json");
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
