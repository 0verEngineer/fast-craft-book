package org.overengineer.fastcraftbook.devtest;

import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.state.CraftabilityState;

import static org.overengineer.fastcraftbook.devtest.DevTest.cmd;

/** The in-game test scenarios. */
final class Scenarios {
    private Scenarios() {
    }

    static Scenario create(String name) {
        Scenario s = new Scenario();
        s.log("scenario=" + name);
        s.step("wait for index", 20 * 180, mc -> BookRuntime.state() != null);
        s.sleep(40);
        s.run("clear", mc -> cmd(mc, "clear @p"));
        s.sleep(5);
        s.run("empty inventory", mc -> DevTest.logCandidates(s, "V3 empty inventory"));
        phase0(s);
        return s;
    }

    /** Phase 0: V1 and V3 numbers in the dev client. */
    static void phase0(Scenario s) {
        s.run("V1", mc -> DevTest.measureLayoutDrawables(s, 2000));
        s.run("give realistic inventory", mc -> {
            String[] items = {"oak_log 32", "oak_planks 64", "stick 32", "cobblestone 64", "iron_ingot 20", "coal 16",
                    "redstone 30", "string 10", "gold_ingot 8", "diamond 3", "glass 16", "sand 32", "leather 6",
                    "wheat 12", "white_wool 8", "copper_ingot 14", "stone 64", "quartz 9", "slime_ball 4",
                    "torch 32", "bread 10", "flint 5", "feather 7", "gunpowder 6", "paper 12", "sugar_cane 9",
                    "bone_meal 20", "clay_ball 16", "spruce_planks 20", "birch_log 10", "iron_nugget 30",
                    "gold_nugget 12", "lapis_lazuli 18"};
            for (String it : items) {
                cmd(mc, "give @p minecraft:" + it);
            }
        });
        s.sleep(10);
        s.run("V3 realistic", mc -> DevTest.logCandidates(s, "V3 realistic inventory"));
        s.run("V3 cascade timing", mc -> DevTest.measureCascade(s, mc));
        s.run("delta", mc -> cmd(mc, "give @p minecraft:blaze_rod 1"));
        s.sleep(5);
        s.run("V3 delta", mc -> {
            CraftabilityState st = BookRuntime.state();
            s.check(st != null && st.count(net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(
                    net.minecraft.world.item.Items.BLAZE_ROD)) == 1, "watcher picked up delta");
            DevTest.logCandidates(s, "V3 after delta");
        });
    }
}
