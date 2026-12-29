package org.overengineer.fastcraftbook.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.overengineer.fastcraftbook.DiagnosticsReport;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.ui.PageAnimation;

import java.util.function.BiConsumer;

/**
 * The {@code /fastcraftbook} command: {@code set pagesound <id>} (plan 7.6, equivalent of brbe's
 * {@code /brbe set pagesound}). Client-side command; the id is validated against the sounds the
 * client knows (including resource-pack sounds) and played once as a preview.
 * {@code /fastcraftbook set pagesound default} restores the default, {@code get pagesound} shows the
 * current one. {@code /fastcraftbook diag}
 * writes the diagnostics report ({@link DiagnosticsReport}) to the chat and the log.
 * {@code /fastcraftbook resetlayout} puts the book back to where it is after the installation.
 *
 * <p>Generic over the command source: NeoForge's client commands use {@code CommandSourceStack},
 * Fabric's their own source; the loader module passes how to answer.
 */
public final class FastCraftBookCommand {
    private FastCraftBookCommand() {
    }

    /**
     * @param success sends a feedback line to the player
     * @param failure sends an error line to the player
     */
    public static <S> LiteralArgumentBuilder<S> build(BiConsumer<S, Component> success, BiConsumer<S, Component> failure) {
        return LiteralArgumentBuilder.<S>literal("fastcraftbook")
                .then(LiteralArgumentBuilder.<S>literal("set")
                        .then(LiteralArgumentBuilder.<S>literal("pagesound")
                                .then(LiteralArgumentBuilder.<S>literal("default").executes(ctx -> set(ctx,
                                        ResourceLocation.parse(FastCraftBookConfig.DEFAULT_PAGE_FLIP_SOUND), success, failure)))
                                .then(RequiredArgumentBuilder.<S, ResourceLocation>argument("id", ResourceLocationArgument.id())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(
                                                Minecraft.getInstance().getSoundManager().getAvailableSounds(), builder))
                                        .executes(ctx -> set(ctx, ctx.getArgument("id", ResourceLocation.class), success,
                                                failure)))))
                .then(LiteralArgumentBuilder.<S>literal("diag").executes(ctx -> {
                    for (String line : DiagnosticsReport.forCommand()) {
                        success.accept(ctx.getSource(), Component.literal(line));
                    }
                    success.accept(ctx.getSource(), Component.translatable("fastcraftbook.command.diag.logged"));
                    return 1;
                }))
                .then(LiteralArgumentBuilder.<S>literal("resetlayout").executes(ctx -> {
                    BookPanel.resetToFactory();
                    success.accept(ctx.getSource(), Component.translatable("fastcraftbook.command.resetlayout.done"));
                    return 1;
                }))
                .then(LiteralArgumentBuilder.<S>literal("get")
                        .then(LiteralArgumentBuilder.<S>literal("pagesound").executes(ctx -> {
                            success.accept(ctx.getSource(), Component.literal(
                                    FastCraftBookConfig.string(FastCraftBookConfig.PAGE_FLIP_SOUND)));
                            return 1;
                        })));
    }

    private static <S> int set(CommandContext<S> ctx, ResourceLocation id, BiConsumer<S, Component> success,
                               BiConsumer<S, Component> failure) {
        if (Minecraft.getInstance().getSoundManager().getSoundEvent(id) == null) {
            failure.accept(ctx.getSource(), Component.translatable("fastcraftbook.command.pagesound.unknown", id.toString()));
            return 0;
        }
        FastCraftBookConfig.setString(FastCraftBookConfig.PAGE_FLIP_SOUND, id.toString());
        PageAnimation.playSound();
        success.accept(ctx.getSource(), Component.translatable("fastcraftbook.command.pagesound.set", id.toString()));
        return 1;
    }
}
