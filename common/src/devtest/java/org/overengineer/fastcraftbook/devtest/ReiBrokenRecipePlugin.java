package org.overengineer.fastcraftbook.devtest;

import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayCategory;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import me.shedaniel.rei.api.client.gui.Renderer;

import java.util.List;
import java.util.Optional;

/**
 * Dev only (loaded by REI only): a display in its own category whose origin, a vanilla recipe, throws when read, once
 * the test switches {@link IndexTests#brokenVanilla} on. The index must skip it, count it and write one warning line
 * ({@link IndexTests}); the JEI counterpart is the plugin in {@link SyntheticRecipesPlugin}.
 */
public class ReiBrokenRecipePlugin implements REIClientPlugin {
    static final CategoryIdentifier<BrokenDisplay> ID = CategoryIdentifier.of("fcbtest", "broken");

    static final CategoryIdentifier<OpaqueDisplay> OPAQUE = CategoryIdentifier.of("fcbtest", "opaque");

    /** A display that says what it needs only when asked, and then what {@link IndexTests#opaqueInput} says (M33). */
    static final class OpaqueDisplay implements Display {
        private final Identifier id;

        OpaqueDisplay(String id) {
            this.id = Identifier.fromNamespaceAndPath("fcbtest", id);
        }

        @Override
        public List<EntryIngredient> getInputEntries() {
            return List.of(EntryIngredients.of(IndexTests.opaqueInputNow()));
        }

        @Override
        public List<EntryIngredient> getOutputEntries() {
            return List.of(EntryIngredients.of(new net.minecraft.world.item.ItemStack(IndexTests.opaqueOutput, IndexTests.opaqueCount)));
        }

        @Override
        public CategoryIdentifier<?> getCategoryIdentifier() {
            return OPAQUE;
        }

        @Override
        public me.shedaniel.rei.api.common.display.@org.jetbrains.annotations.Nullable DisplaySerializer<? extends Display> getSerializer() {
            return null;
        }

        @Override
        public Optional<Identifier> getDisplayLocation() {
            return Optional.of(id);
        }
    }

    @Override
    public void registerCategories(CategoryRegistry registry) {
        registry.add(new DisplayCategory<BrokenDisplay>() {
            @Override
            public CategoryIdentifier<? extends BrokenDisplay> getCategoryIdentifier() {
                return ID;
            }

            @Override
            public Component getTitle() {
                return Component.literal("Broken recipe (test)");
            }

            @Override
            public Renderer getIcon() {
                return EntryStacks.of(Items.BARRIER);
            }
        });
        registry.add(new DisplayCategory<OpaqueDisplay>() {
            @Override
            public CategoryIdentifier<? extends OpaqueDisplay> getCategoryIdentifier() {
                return OPAQUE;
            }

            @Override
            public Component getTitle() {
                return Component.literal("Opaque recipes (test)");
            }

            @Override
            public Renderer getIcon() {
                return EntryStacks.of(Items.BARRIER);
            }
        });
    }

    @Override
    public void registerDisplays(DisplayRegistry registry) {
        registry.add(new BrokenDisplay(), BrokenRecipe.holder(IndexTests.BROKEN_VIEWER_ID));
        registry.add(new OpaqueDisplay("opaque_1"));
        registry.add(new OpaqueDisplay("opaque_2"));
    }

    static final class BrokenDisplay implements Display {
        @Override
        public List<EntryIngredient> getInputEntries() {
            return List.of(EntryIngredients.of(Items.STRUCTURE_VOID));
        }

        @Override
        public List<EntryIngredient> getOutputEntries() {
            return List.of(EntryIngredients.of(Items.BARRIER));
        }

        @Override
        public CategoryIdentifier<?> getCategoryIdentifier() {
            return ID;
        }

        @Override
        public me.shedaniel.rei.api.common.display.@org.jetbrains.annotations.Nullable DisplaySerializer<? extends Display> getSerializer() {
            return null;
        }

        @Override
        public Optional<Identifier> getDisplayLocation() {
            return Optional.of(IndexTests.BROKEN_VIEWER_ID);
        }
    }
}
