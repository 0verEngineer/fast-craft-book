package org.overengineer.fastcraftbook.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.ui.PageAnimation;

/**
 * {@code /fastcraftbook set pagesound <id>} (plan 7.6, equivalent of brbe's
 * {@code /brbe set pagesound}). Client-side command; the id is validated against the sounds the
 * client knows (including resource-pack sounds) and played once as a preview.
 * {@code /fastcraftbook set pagesound default} restores the default.
 */
public final class PageSoundCommand {
    private PageSoundCommand() {
    }

    public static void register(RegisterClientCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("fastcraftbook")
                .then(Commands.literal("set")
                        .then(Commands.literal("pagesound")
                                .then(Commands.literal("default").executes(ctx -> set(ctx,
                                        ResourceLocation.parse(FastCraftBookConfig.DEFAULT_PAGE_FLIP_SOUND))))
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(
                                                Minecraft.getInstance().getSoundManager().getAvailableSounds(), builder))
                                        .executes(ctx -> set(ctx, ResourceLocationArgument.getId(ctx, "id"))))))
                .then(Commands.literal("get")
                        .then(Commands.literal("pagesound").executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    FastCraftBookConfig.string(FastCraftBookConfig.PAGE_FLIP_SOUND)), false);
                            return 1;
                        }))));
    }

    private static int set(CommandContext<CommandSourceStack> ctx, ResourceLocation id) {
        if (Minecraft.getInstance().getSoundManager().getSoundEvent(id) == null) {
            ctx.getSource().sendFailure(Component.translatable("fastcraftbook.command.pagesound.unknown", id.toString()));
            return 0;
        }
        FastCraftBookConfig.setString(FastCraftBookConfig.PAGE_FLIP_SOUND, id.toString());
        PageAnimation.playSound();
        ctx.getSource().sendSuccess(() -> Component.translatable("fastcraftbook.command.pagesound.set", id.toString()), false);
        return 1;
    }
}
