package zavi.livingarmor;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import zavi.livingarmor.link.Links;

/**
 * /livingarmor: the answers to being asked (the chat buttons run these),
 * taking off what one wears, and for operators, taking it off somebody.
 */
final class Say {
    private Say() {}

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("livingarmor")
                .then(Commands.literal("yes").executes(c -> answer(c.getSource(), true)))
                .then(Commands.literal("no").executes(c -> answer(c.getSource(), false)))
                .then(Commands.literal("off").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    if (Links.takeOff(player, Links.End.WEARER_LEFT) || Links.act(player, Links.LEAVE) == null) {
                        return 1;
                    }
                    c.getSource().sendFailure(Component.translatable("psycho_living_armor.worn.cannot.not_worn"));
                    return 0;
                }))
                .then(Commands.literal("dispel").requires(s -> s.hasPermission(2)).then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer player = EntityArgument.getPlayer(c, "player");
                    boolean done = Links.takeOff(player, Links.End.DISPELLED);
                    if (Links.ofArmor(player.getUUID()) != null) {
                        Links.end(Links.ofArmor(player.getUUID()), Links.End.DISPELLED);
                        done = true;
                    }
                    if (!done) {
                        c.getSource().sendFailure(Component.translatable("psycho_living_armor.worn.cannot.not_worn"));
                        return 0;
                    }
                    return 1;
                }))));
    }

    private static int answer(CommandSourceStack source, boolean yes) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!Links.answer(source.getPlayerOrException(), yes)) {
            source.sendFailure(Component.translatable("psycho_living_armor.worn.cannot.unasked"));
            return 0;
        }
        return 1;
    }
}
