"""Turns a copy of a worktree (packtest/src-<ver>) into a pack-driver build.

Usage: python -I patch_copy.py <copy dir> <loader dir name: neoforge|forge>
Adds PackScenario, PackDump, PackWindow and the WindowMixin (window created hidden/unfocused, placed
on the secondary monitor), makes DevTest dispatch -Dfastcraftbook.devtest=pack to PackScenario,
lets BackgroundWindow re-check the window position every frame, registers the mixin config and adds
a packDriverJar task (devtest classes without the synthetic JEI plugin and the fcbtest data). For
forge (1.20.1, SRG names at runtime) a remapPackDriverJar task remaps it.
Never run this on a real worktree.
"""
import pathlib
import re
import shutil
import sys

copy = pathlib.Path(sys.argv[1])
loader = sys.argv[2]
_packtest = pathlib.Path(__file__).resolve().parents[2] / 'packtest'
if not copy.resolve().is_relative_to(_packtest.resolve()):
    raise SystemExit(f'{copy.resolve()} is not under {_packtest.resolve()}: only for copies in packtest/')
here = pathlib.Path(__file__).resolve().parent
dt = copy / 'common/src/devtest/java/org/overengineer/fastcraftbook/devtest'
# the version's test harness decides which variant of the driver's few version-specific parts fits
harness_window = (dt / 'BackgroundWindow.java').read_text(encoding='utf-8')
sdl = 'org.lwjgl.sdl' in harness_window  # 26.3: SDL3 window, no GLFW
for name in ('PackScenario.java', 'PackLayout.java'):
    scenario = (here / name).read_text(encoding='utf-8')
    if 'mc.gui.setScreen' in (dt / 'DevTest.java').read_text(encoding='utf-8'):
        # 26.2 and newer: the screen lives in Minecraft.gui
        scenario = re.sub(r'\b(mc|m)\.setScreen\(', r'\1.gui.setScreen(', scenario)
        scenario = re.sub(r'\bmc\.screen\b', 'mc.gui.screen()', scenario)
    # the window handle as the harness gets it, and SDL's call on 26.3
    handle = re.search(r'long window = (mc\.getWindow\(\)\.\w+\(\));', harness_window).group(1)
    scenario = scenario.replace('mc.getWindow().getWindow()', handle)
    if sdl:
        scenario = scenario.replace('import org.lwjgl.glfw.GLFW;', 'import org.lwjgl.sdl.SDLVideo;')
        scenario = scenario.replace('GLFW.glfwSetWindowSize(', 'SDLVideo.SDL_SetWindowSize(')
    (dt / name).write_text(scenario, encoding='utf-8')
shutil.copy(here / ('PackWindow-sdl.java' if sdl else 'PackWindow.java'), dt / 'PackWindow.java')
(dt / 'mixin').mkdir(exist_ok=True)
mixin = 'WindowMixin-sdl.java' if sdl else 'WindowMixin-forge.java' if loader == 'forge' else 'WindowMixin.java'
shutil.copy(here / mixin, dt / 'mixin' / 'WindowMixin.java')
res = copy / loader / 'src/devtest/resources'
shutil.copy(here / 'fcbpack.mixins.json', res / 'fcbpack.mixins.json')

# content hash of a recipe handle, as the version's JeiSnapshot computes it
snap = (copy / 'common/src/main/java/org/overengineer/fastcraftbook/viewer/jei/JeiSnapshot.java').read_text(encoding='utf-8')
# since the per-category cache (fcb-cache-7) contentHash takes the items by name (ItemNameHashes)
names = ', names()' if 'ItemNameHashes' in snap else ''
names_field = '''private static org.overengineer.fastcraftbook.viewer.ItemNameHashes names;

    private static org.overengineer.fastcraftbook.viewer.ItemNameHashes names() {
        if (names == null) names = new org.overengineer.fastcraftbook.viewer.ItemNameHashes();
        return names;
    }

    ''' if names else ''
if 'contentHash(holder.value()' in snap:
    ch = names_field + '''static long contentHash(Object handle, net.minecraft.core.RegistryAccess ra) {
        return handle instanceof net.minecraft.world.item.crafting.RecipeHolder<?> h ? IndexCacheStore.contentHash(h.value(), ra''' + names + ''') : 0;
    }'''
else:
    ch = names_field + '''static long contentHash(Object handle, net.minecraft.core.RegistryAccess ra) {
        return handle instanceof net.minecraft.world.item.crafting.Recipe<?> h ? IndexCacheStore.contentHash(h, ra''' + names + ''') : 0;
    }'''
# split of the cache-load 'key' step (items by name, global key incl. tags, JEI registry names, content hashes)
if names and 'contentHash(holder.value()' in snap and copy.name.endswith('1.21.1'):
    # the Recipe API (getIngredients, getResultItem) this reads is 1.21.1's: a stub elsewhere
    tm = '''@SuppressWarnings({"unchecked", "rawtypes"})
    static String timings(Minecraft mc) {
        RecipeIndex idx = BookRuntime.index();
        var ra = mc.level.registryAccess();
        StringBuilder sb = new StringBuilder(" timings(ms):");
        for (int round = 0; round < 3; round++) {
            long t0 = System.nanoTime();
            var items = new org.overengineer.fastcraftbook.viewer.ItemNameHashes();
            long t1 = System.nanoTime();
            IndexCacheStore.key("jei", "en_us", true, items);
            long t2 = System.nanoTime();
            long acc = 0;
            for (int r = 0; r < idx.recipeCount; r++) {
                Object cat = idx.categoryHandle[idx.recipeCategoryId[r]];
                try {
                    Object id = ((mezz.jei.api.recipe.category.IRecipeCategory) cat).getRegistryName(idx.recipeHandle[r]);
                    acc += id == null ? 0 : id.hashCode();
                } catch (RuntimeException | LinkageError e) {
                    acc++;
                }
            }
            long t3 = System.nanoTime();
            int holders = 0;
            for (int r = 0; r < idx.recipeCount; r++) {
                if (idx.recipeHandle[r] instanceof net.minecraft.world.item.crafting.RecipeHolder<?> h) {
                    acc += IndexCacheStore.contentHash(h.value(), ra, items);
                    holders++;
                }
            }
            long t4 = System.nanoTime();
            sb.append(String.format(java.util.Locale.ROOT, " [items=%.1f key=%.1f regName=%.1f contentHash=%.1f (holders=%d) acc=%d]",
                    (t1 - t0) / 1e6, (t2 - t1) / 1e6, (t3 - t2) / 1e6, (t4 - t3) / 1e6, holders, acc & 0xff));
        }
        // where contentHash spends its time: per category and recipe class, ingredients vs result
        java.util.Map<String, long[]> per = new java.util.HashMap<>();
        long ingT = 0, resT = 0;
        for (int r = 0; r < idx.recipeCount; r++) {
            if (!(idx.recipeHandle[r] instanceof net.minecraft.world.item.crafting.RecipeHolder<?> h)) continue;
            var recipe = h.value();
            long a = System.nanoTime();
            try {
                for (var ing : recipe.getIngredients()) {
                    ing.getItems();
                }
            } catch (RuntimeException | LinkageError e) {
                // counted like contentHash does
            }
            long b = System.nanoTime();
            try {
                recipe.getResultItem(ra);
            } catch (RuntimeException | LinkageError e) {
                // same
            }
            long c = System.nanoTime();
            ingT += b - a;
            resT += c - b;
            String k = idx.categoryUid[idx.recipeCategoryId[r]] + " " + recipe.getClass().getName();
            long[] v = per.computeIfAbsent(k, x -> new long[3]);
            v[0] += b - a;
            v[1] += c - b;
            v[2]++;
        }
        sb.append(String.format(java.util.Locale.ROOT, " split: ingredients+getItems=%.1f result=%.1f; top:", ingT / 1e6, resT / 1e6));
        per.entrySet().stream().sorted((x, y) -> Long.compare(y.getValue()[0] + y.getValue()[1], x.getValue()[0] + x.getValue()[1]))
                .limit(15).forEach(e -> sb.append(String.format(java.util.Locale.ROOT, " {%s n=%d ing=%.1f res=%.1f}", e.getKey(),
                        e.getValue()[2], e.getValue()[0] / 1e6, e.getValue()[1] / 1e6)));
        return sb.toString();
    }'''
else:
    tm = '''static String timings(Minecraft mc) {
        return "";
    }'''
(dt / 'PackDump.java').write_text((here / 'PackDump.java').read_text(encoding='utf-8').replace('/*CONTENT_HASH*/', ch).replace('/*TIMINGS*/', tm), encoding='utf-8')

# M27 analysis helpers (finer key split, stream codec hash, ItemVariants misses): 1.21.1 only, a stub elsewhere
extra = here / 'PackDumpExtra-1.21.1.java'
if copy.name.endswith('1.21.1') and extra.exists():
    shutil.copy(extra, dt / 'PackDumpExtra.java')
else:
    stub = ['package org.overengineer.fastcraftbook.devtest;', '', 'final class PackDumpExtra {',
            '    static String run(net.minecraft.client.Minecraft mc) {', '        return "";', '    }', '',
            '    static String variantMisses() {', '        return "";', '    }', '}', '']
    (dt / 'PackDumpExtra.java').write_text(chr(10).join(stub), encoding='utf-8')

devtest = dt / 'DevTest.java'
src = devtest.read_text(encoding='utf-8')
old = 'scenario = Scenarios.create(SCENARIO);'
new = 'scenario = SCENARIO.equals("pack") ? PackScenario.create() : Scenarios.create(SCENARIO);'
if new not in src:
    assert old in src, 'DevTest.onTick changed, adapt patch_copy.py'
    devtest.write_text(src.replace(old, new), encoding='utf-8')

bw = dt / 'BackgroundWindow.java'
b = bw.read_text(encoding='utf-8')
if 'PackWindow.recheck' not in b:
    expr = re.search(r'long window = (mc\.getWindow\(\)\.\w+\(\));', b).group(1)
    b = b.replace('        if (placed) {\n            return;\n        }',
                  '        if (placed) {\n            Minecraft mcw = Minecraft.getInstance();\n            PackWindow.recheck('
                  + expr.replace('mc.', 'mcw.') + ');\n            return;\n        }', 1)
    assert 'PackWindow.recheck' in b, 'BackgroundWindow changed, adapt patch_copy.py'
    bw.write_text(b, encoding='utf-8')

toml = res / 'META-INF' / ('neoforge.mods.toml' if loader == 'neoforge' else 'mods.toml')
t = toml.read_text(encoding='utf-8')
if loader == 'neoforge' and 'fcbpack.mixins.json' not in t:
    t = t.replace('[[mods]]', '[[mixins]]\nconfig="fcbpack.mixins.json"\n\n[[mods]]', 1)
    toml.write_text(t, encoding='utf-8')

gradle = copy / loader / 'build.gradle'
g = gradle.read_text(encoding='utf-8')
if 'packDriverJar' not in g:
    g += '''

// ---- pack-test driver build only (added by tools/packtest/patch_copy.py to a copy)
tasks.register('packDriverJar', Jar) {
    dependsOn 'devtestClasses'
    from sourceSets.devtest.output
    exclude 'org/overengineer/fastcraftbook/devtest/SyntheticRecipesPlugin*'
    exclude 'data/fcbtest/**'
    exclude 'data/**/fcbtest*'
    exclude '*refmap*.json'
    manifest { attributes('MixinConfigs': 'fcbpack.mixins.json') }
    archiveBaseName = 'fcb-pack-driver'
    archiveClassifier = 'dev'
    destinationDirectory = rootProject.file('build/packdriver')
}
'''
    if loader == 'forge':
        g += '''
tasks.register('remapPackDriverJar', net.fabricmc.loom.task.RemapJarTask) {
    dependsOn 'packDriverJar'
    inputFile = tasks.named('packDriverJar').flatMap { it.archiveFile }
    archiveBaseName = 'fcb-pack-driver'
    archiveClassifier = ''
    destinationDirectory = rootProject.file('build/packdriver')
}
'''
    gradle.write_text(g, encoding='utf-8')
elif "exclude '*refmap*.json'" not in g:
    g = g.replace("    exclude 'data/**/fcbtest*'\n", "    exclude 'data/**/fcbtest*'\n    exclude '*refmap*.json'\n    manifest { attributes('MixinConfigs': 'fcbpack.mixins.json') }\n", 1)
    gradle.write_text(g, encoding='utf-8')
print('patched', copy)
