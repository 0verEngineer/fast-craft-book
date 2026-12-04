package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.viewer.IndexCacheStore;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Throwaway pack-test driver: dumps what the index cache key is made of (items, mods, recipes per
 * category with their content hash) so two logins can be diffed (cache miss investigation).
 */
final class PackDump {
    private PackDump() {
    }

    static String write(Minecraft mc) {
        RecipeIndex idx = BookRuntime.index();
        var ra = mc.level.registryAccess();
        Path out = Path.of(mc.gameDirectory.getPath(), "fcb-pack-dump-" + System.currentTimeMillis() + ".txt");
        try (BufferedWriter w = Files.newBufferedWriter(out, StandardCharsets.UTF_8)) {
            List<String> items = new ArrayList<>();
            int n = BuiltInRegistries.ITEM.size();
            for (int i = 0; i < n; i++) items.add(String.valueOf(BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(i))));
            w.write("ITEMS\t" + n + "\t" + sha(items) + "\n");
            for (int i = 0; i < n; i++) w.write("ITEM\t" + i + "\t" + items.get(i) + "\n");
            List<String> mods = new ArrayList<>(Platform.get().modVersions());
            mods.sort(null);
            w.write("MODS\t" + mods.size() + "\t" + sha(mods) + "\n");
            for (String m : mods) w.write("MOD\t" + m + "\n");
            for (int c = 0; c < idx.categoryCount(); c++) {
                w.write("CAT\t" + idx.categoryUid[c] + "\t" + idx.categoryOrder[c].length + "\n");
            }
            for (int r = 0; r < idx.recipeCount; r++) {
                long h = 0;
                try {
                    h = contentHash(idx.recipeHandle[r], ra);
                } catch (RuntimeException e) {
                    h = -1;
                }
                w.write("R\t" + idx.recipeKey[r] + "\t" + Long.toHexString(h) + "\t" + idx.recipeHandle[r].getClass().getName() + "\n");
            }
        } catch (Exception e) {
            return "dump failed: " + e;
        }
        return out.toString() + timings(mc) + PackDumpExtra.run(mc);
    }

    /*TIMINGS*/

    private static String sha(List<String> list) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        for (String s : list) md.update((s + "\n").getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(md.digest()).substring(0, 12);
    }

    /*CONTENT_HASH*/
}
