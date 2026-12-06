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
 * taking off what one wears, one's progress, the Rite of Steel, and for
 * operators, taking it off somebody.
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
                .then(Commands.literal("progress").executes(c -> {
                    zavi.livingarmor.race.Ritual.tell(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("offer").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    String why = zavi.livingarmor.race.Ritual.offer(player);
                    if (why != null) {
                        c.getSource().sendFailure(Component.translatable("psycho_living_armor.rite.cannot." + why));
                        return 0;
                    }
                    player.sendSystemMessage(Component.translatable("psycho_living_armor.rite.given",
                            (long) zavi.livingarmor.race.Deeds.of(player, zavi.livingarmor.race.Deeds.RITUAL), (long) Math.ceil(Config.get().evolving.dreadRitualPieces)));
                    return 1;
                }))
                .then(Commands.literal("ascend").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    String why = zavi.livingarmor.skill.Ultimates.cannotAscend(player);
                    if (why != null) {
                        c.getSource().sendFailure(Component.translatable("psycho_living_armor.ascend.cannot." + why));
                        return 0;
                    }
                    zavi.livingarmor.net.Net.send(player, new zavi.livingarmor.net.Net.Open(zavi.livingarmor.net.Net.Open.ASCEND));
                    return 1;
                }).then(Commands.literal("hephaestus").executes(c -> ascend(c.getSource(), zavi.livingarmor.skill.Ultimates.HEPHAESTUS)))
                        .then(Commands.literal("aegis").executes(c -> ascend(c.getSource(), zavi.livingarmor.skill.Ultimates.AEGIS))))
                .then(Commands.literal("domain").then(Commands.literal("end").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    if (zavi.livingarmor.skill.Domain.of(player.getUUID()) == null) {
                        c.getSource().sendFailure(Component.translatable("psycho_living_armor.domain.cannot.none"));
                        return 0;
                    }
                    zavi.livingarmor.skill.Domain.end(c.getSource().getServer(), player.getUUID(), "ended");
                    return 1;
                })))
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

    private static int ascend(CommandSourceStack source, String which) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String why = zavi.livingarmor.skill.Ultimates.choose(source.getPlayerOrException(), which);
        if (why != null) {
            source.sendFailure(Component.translatable("psycho_living_armor.ascend.cannot." + why));
            return 0;
        }
        return 1;
    }

    private static int answer(CommandSourceStack source, boolean yes) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!Links.answer(source.getPlayerOrException(), yes)) {
            source.sendFailure(Component.translatable("psycho_living_armor.worn.cannot.unasked"));
            return 0;
        }
        return 1;
    }
}
