package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.ui.BookPanel;

import java.util.ArrayList;
import java.util.List;

/**
 * Screens the book has nothing for (no recipe viewer handler for any category): the book must not
 * show there, not even for one frame. It used to draw the full panel in the first frame, before
 * the station was resolved, and vanish in the second (a flicker at Mekanism machines, the
 * grindstone, the loom). Screens that do have a station must show the book from the first frame.
 */
final class UnsupportedScreenTests {
    private UnsupportedScreenTests() {
    }

    private record Target(String name, Block block, int dx) {
    }

    static void add(Scenario s) {
        List<Target> targets = new ArrayList<>();
        targets.add(new Target("stonecutter", Blocks.STONECUTTER, 3));
        targets.add(new Target("grindstone", Blocks.GRINDSTONE, 5));
        targets.add(new Target("loom", Blocks.LOOM, -5));
        targets.add(new Target("cartography table", Blocks.CARTOGRAPHY_TABLE, 6));
        // with -Pstorage: a Mekanism machine (looked up by name, Mekanism is not on every runtime)
        Block mek = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("mekanism:enrichment_chamber"));
        if (mek != Blocks.AIR) {
            targets.add(new Target("mekanism enrichment chamber", mek, -6));
        }
        int[] without = {0};
        for (Target t : targets) {
            s.run("unsupported: close screen before " + t.name, mc -> mc.player.closeContainer());
            s.sleep(5);
            // placed first, opened later: a block entity's menu opened in the same tick reaches the
            // client before the block entity does (Mekanism then disconnects)
            s.run("unsupported: place " + t.name, mc -> place(mc, t.block, t.dx));
            s.sleep(10);
            s.run("unsupported: open " + t.name, mc -> open(mc, t.dx));
            // the screen rendered a few frames with its panel object (created on screen init)
            s.step("unsupported: " + t.name + " screen", 200, mc -> mc.screen instanceof AbstractContainerScreen<?> acs
                    && !(acs.getMenu() instanceof InventoryMenu) && BookController.panel() != null
                    && BookController.debugHostFrames() >= 10);
            s.run("unsupported: " + t.name + " checks", mc -> {
                BookPanel p = BookController.panel();
                int drawn = p.debugDrawnFrames();
                int frames = BookController.debugHostFrames();
                String what = t.name + " (" + mc.screen.getClass().getSimpleName() + ", categories "
                        + Scenarios.categories(p) + ", drawn in " + drawn + " of " + frames + " frames)";
                if (p.debugHasStation()) {
                    s.check(drawn >= frames, "book shown from the first frame at " + what);
                } else {
                    without[0]++;
                    s.check(drawn == 0, "no book drawn in any frame at " + what);
                    s.check(BookController.exclusionAreas().isEmpty(), "no exclusion area for the viewer at " + t.name);
                    s.screenshot(mc, "unsupported-" + t.name.replace(' ', '-'));
                }
            });
        }
        s.run("unsupported: close screen", mc -> {
            mc.player.closeContainer();
            s.check(without[0] >= 2, "the test met screens without a station (" + without[0] + ")");
        });
        s.sleep(5);
    }

    /** Places the block on the server. */
    private static void place(Minecraft mc, Block block, int dx) {
        DevTest.onServer(mc, p -> {
            BlockPos pos = p.blockPosition().offset(dx, 0, 2);
            BlockState state = block.defaultBlockState();
            if (state.hasProperty(BlockStateProperties.ATTACH_FACE)) {
                state = state.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR); // the grindstone hangs on a wall by default
            }
            p.serverLevel().setBlockAndUpdate(pos, state);
        });
    }

    /** Right-clicks the placed block on the server, like a player (Mekanism machines open that way). */
    private static void open(Minecraft mc, int dx) {
        DevTest.onServer(mc, p -> {
            BlockPos pos = p.blockPosition().offset(dx, 0, 2);
            Vec3 hit = Vec3.atCenterOf(pos).add(0, 0.45, 0);
            p.gameMode.useItemOn(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(hit, Direction.UP, pos, false));
        });
    }
}
