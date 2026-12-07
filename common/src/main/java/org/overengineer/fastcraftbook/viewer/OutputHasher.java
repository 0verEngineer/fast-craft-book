package org.overengineer.fastcraftbook.viewer;

import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import org.overengineer.fastcraftbook.index.OutputHash;
import org.overengineer.fastcraftbook.index.RecipeInput;

import java.util.function.Supplier;

/**
 * Hashes what an extraction delivered ({@link OutputHash}) with this session's item names and variants. The
 * variants come from a supplier: the background check reads with a table of its own.
 */
public final class OutputHasher {
    private final ItemNameHashes items;
    private final Supplier<ItemVariants> variants;
    private final RegistryOps<Tag> ops;

    public OutputHasher(ItemNameHashes items, Supplier<ItemVariants> variants, RegistryOps<Tag> ops) {
        this.items = items;
        this.variants = variants;
        this.ops = ops;
    }

    public long element(RecipeInput in) {
        return OutputHash.element(in, this::item);
    }

    private long item(int id) {
        return id < items.size() ? items.of(id) : variants.get().stableHash(id, ops, items);
    }

    /** Diagnostics only: the recipe as the extraction delivered it, items by name, variants with their components. */
    public String describe(RecipeInput in) {
        StringBuilder sb = new StringBuilder("slots ");
        int[][] slots = in.slotItems();
        for (int s = 0; s < slots.length; s++) {
            sb.append(s == 0 ? "" : " ; ");
            if (slots[s] == null) {
                sb.append("none");
                continue;
            }
            java.util.List<String> names = new java.util.ArrayList<>();
            for (int id : slots[s]) {
                names.add(name(id));
            }
            java.util.Collections.sort(names);
            sb.append(names.size() > 6 ? names.subList(0, 6) + "+" + (names.size() - 6) : names.toString());
            sb.append(" x").append(in.slotAmounts() == null || s >= in.slotAmounts().length ? 1 : in.slotAmounts()[s]);
            if (in.slotAlwaysSat() != null && s < in.slotAlwaysSat().length && in.slotAlwaysSat()[s]) {
                sb.append(" always");
            }
        }
        sb.append(" -> ").append(name(in.resultItem())).append(" x").append(in.resultCount()).append(" resultKey=")
                .append(in.resultKey()).append(" fits=").append(in.fits2x2()).append('/').append(in.fits3x3())
                .append(" approx=").append(in.approximated());
        return sb.toString();
    }

    private String name(int id) {
        if (id >= 0 && id < items.size()) {
            return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(id)).toString();
        }
        net.minecraft.world.item.ItemStack stack = variants.get().stack(id);
        return stack == null ? "#" + id : stack + " " + stack.getComponentsPatch();
    }
}
