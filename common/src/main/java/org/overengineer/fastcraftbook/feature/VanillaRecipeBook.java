package org.overengineer.fastcraftbook.feature;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * The vanilla recipe book as seen from the viewer's recipes. Since 1.21.2 the client no longer
 * has the recipes themselves: its recipe book holds {@link RecipeDisplayEntry display entries}
 * with numeric ids the server assigned, and nothing on the client links a {@link RecipeHolder}
 * (which the viewer got from its server part, or from the integrated server) to such an id.
 * <ul>
 *   <li>Singleplayer: the integrated server's recipe manager maps a recipe to its display ids and
 *   the player's server-side recipe book says exactly what is unlocked.</li>
 *   <li>Multiplayer: "unlocked" is approximated by the result item (some unlocked display entry
 *   makes that item); "new" markers and the vanilla placement fallback are not available.</li>
 * </ul>
 */
public final class VanillaRecipeBook {
    private static @Nullable BitSet unlockedResults;
    private static int unlockedResultsSize = -1;

    private VanillaRecipeBook() {
    }

    private static @Nullable MinecraftServer server() {
        Minecraft mc = Minecraft.getInstance();
        return mc.hasSingleplayerServer() ? mc.getSingleplayerServer() : null;
    }

    private static @Nullable ServerPlayer serverPlayer(MinecraftServer server) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? null : server.getPlayerList().getPlayer(mc.player.getUUID());
    }

    /** True if the player has unlocked the recipe (see the class comment for multiplayer). */
    public static boolean isUnlocked(RecipeHolder<?> holder) {
        MinecraftServer server = server();
        if (server != null) {
            ServerPlayer player = serverPlayer(server);
            return player == null || player.getRecipeBook().contains(holder.id());
        }
        BitSet results = unlockedResults();
        ItemStack result = resultOf(holder);
        return results == null || result.isEmpty() || results.get(BuiltInRegistries.ITEM.getId(result.getItem()));
    }

    /** Display ids of the recipe in the client's recipe book; empty when unknown (multiplayer). */
    public static List<RecipeDisplayId> displayIds(RecipeHolder<?> holder) {
        MinecraftServer server = server();
        if (server == null) {
            return List.of();
        }
        List<RecipeDisplayId> ids = new ArrayList<>(1);
        try {
            server.getRecipeManager().listDisplaysForRecipe(holder.id(), e -> ids.add(e.id()));
        } catch (RuntimeException e) {
            return List.of();
        }
        return ids;
    }

    /** True if vanilla would mark the recipe as new in its recipe book. */
    public static boolean willHighlight(RecipeHolder<?> holder) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return false;
        }
        for (RecipeDisplayId id : displayIds(holder)) {
            if (mc.player.getRecipeBook().willHighlight(id)) {
                return true;
            }
        }
        return false;
    }

    public static void removeHighlight(RecipeHolder<?> holder) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        for (RecipeDisplayId id : displayIds(holder)) {
            if (mc.player.getRecipeBook().willHighlight(id)) {
                mc.player.removeRecipeHighlight(id);
            }
        }
    }

    private static ItemStack resultOf(RecipeHolder<?> holder) {
        try {
            for (var display : holder.value().display()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.level == null) {
                    break;
                }
                ItemStack stack = display.result().resolveForFirstStack(SlotDisplayContext.fromLevel(mc.level));
                if (!stack.isEmpty()) {
                    return stack;
                }
            }
        } catch (RuntimeException ignored) {
            // a recipe whose display cannot be resolved here
        }
        return ItemStack.EMPTY;
    }

    /** Item ids that some unlocked display entry of the client's recipe book makes, rebuilt when the book changes. */
    private static @Nullable BitSet unlockedResults() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return null;
        }
        var collections = mc.player.getRecipeBook().getCollections();
        int size = 0;
        for (var c : collections) {
            size += c.getRecipes().size();
        }
        if (unlockedResults != null && size == unlockedResultsSize) {
            return unlockedResults;
        }
        BitSet bits = new BitSet();
        var context = SlotDisplayContext.fromLevel(mc.level);
        for (var c : collections) {
            for (RecipeDisplayEntry e : c.getRecipes()) {
                try {
                    for (ItemStack s : e.resultItems(context)) {
                        if (!s.isEmpty()) {
                            bits.set(BuiltInRegistries.ITEM.getId(s.getItem()));
                        }
                    }
                } catch (RuntimeException ignored) {
                    // skip an entry that cannot be resolved
                }
            }
        }
        unlockedResults = bits;
        unlockedResultsSize = size;
        return bits;
    }
}
