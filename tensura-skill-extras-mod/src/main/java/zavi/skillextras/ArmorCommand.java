package zavi.skillextras;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * /livingarmor yes | no: answer a Living Armor that asked to be worn (the chat buttons run these).
 * /livingarmor remove: throw off the armour you are wearing.
 * /livingarmor leave: stop being worn (sneaking does the same).
 * /livingarmor progress: for a Living Armor, how far along it is towards its skills.
 */
final class ArmorCommand {
    private ArmorCommand() {}

    static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("livingarmor")
                .then(Commands.literal("yes").executes(c -> answer(c, true)))
                .then(Commands.literal("no").executes(c -> answer(c, false)))
                .then(Commands.literal("remove").executes(ArmorCommand::remove))
                .then(Commands.literal("leave").executes(ArmorCommand::leave))
                .then(Commands.literal("progress").executes(ArmorCommand::progress))));
    }

    private static int answer(CommandContext<CommandSourceStack> c, boolean yes) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!ArmorLink.answer(player, yes)) {
            player.sendSystemMessage(Component.translatable("tensura_skill_extras.armor.nobody_asked").withStyle(ChatFormatting.GRAY));
            return 0;
        }
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!ArmorLink.takeOff(player)) {
            player.sendSystemMessage(Component.translatable("tensura_skill_extras.armor.not_wearing").withStyle(ChatFormatting.GRAY));
            return 0;
        }
        return 1;
    }

    private static int leave(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!ArmorLink.unequip(player.getUUID(), ArmorLink.End.LEFT)) {
            player.sendSystemMessage(Component.translatable("tensura_skill_extras.armor.not_worn").withStyle(ChatFormatting.GRAY));
            return 0;
        }
        return 1;
    }

    private static int progress(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        java.util.List<Component> lines = ArmorLink.progress.apply(player);
        if (lines.isEmpty()) {
            player.sendSystemMessage(Component.translatable("tensura_skill_extras.armor.not_armor").withStyle(ChatFormatting.GRAY));
            return 0;
        }
        lines.forEach(player::sendSystemMessage);
        return 1;
    }
}
