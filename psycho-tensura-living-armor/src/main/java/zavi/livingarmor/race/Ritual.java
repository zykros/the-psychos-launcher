package zavi.livingarmor.race;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import zavi.livingarmor.Config;
import zavi.livingarmor.Gear;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.skill.ArmorSkills;

import java.util.ArrayList;
import java.util.List;

/**
 * The Rite of Steel, and the account a Living Armor can ask for of how
 * far along it is.
 *
 * The rite is what an Enchanted Armor does to become a Dread Armor: it
 * gives up enchanted armor pieces, one at a time, from its hand. A piece
 * given is gone for good. Nothing else about the rite is hidden: the
 * evolution screen counts the pieces like every other deed.
 */
public final class Ritual {
    private Ritual() {}

    /** Gives up the enchanted armor piece in the main hand. Null when done, else a word for why not. */
    public static String offer(Player player) {
        Stage stage = T.stage(player);
        if (stage == null) {
            return "not_armor";
        }
        if (stage != Stage.ENCHANTED) {
            return stage.atLeast(Stage.DREAD) ? "done" : "too_young";
        }
        Config.Evolving e = Config.get().evolving;
        if (Deeds.of(player, Deeds.RITUAL) >= e.dreadRitualPieces) {
            return "done";
        }
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (held.isEmpty() || !Gear.slotOf(held).isArmor()) {
            return "no_piece";
        }
        if (Gear.enchantedness(held) < e.ritualEnchantLevels) {
            return "not_enchanted";
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Deeds.add(player, Deeds.RITUAL, 1);
        player.inventoryMenu.broadcastChanges();
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 1.2, player.getZ(), 60, 0.4, 0.6, 0.4, 0.8);
            level.sendParticles(ParticleTypes.SOUL, player.getX(), player.getY() + 1, player.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
            level.playSound(null, player.blockPosition(), zavi.livingarmor.Sounds.of("rite"), SoundSource.PLAYERS, 1f, 0.6f);
        }
        return null;
    }

    /** One line of an account: what is counted, how much of it is done, and how much is wanted (0: nothing is wanted, it is only told). */
    public record Line(String key, double done, double wanted) {}

    /** Everything a Living Armor has done, with what its next stage and Armorer ask of it. */
    public static List<Line> account(Player player) {
        List<Line> lines = new ArrayList<>();
        Stage stage = T.stage(player);
        if (stage == null) {
            return lines;
        }
        Config.Evolving e = Config.get().evolving;
        switch (stage) {
            case LIVING -> {
                lines.add(new Line(Deeds.FOUGHT, Deeds.of(player, Deeds.FOUGHT), e.enchantedDamageDealt));
                lines.add(new Line(Deeds.PROTECTED, Deeds.of(player, Deeds.PROTECTED), e.enchantedProtected));
                lines.add(new Line(Deeds.COMMANDED, Deeds.of(player, Deeds.COMMANDED), e.enchantedCommanded));
            }
            case ENCHANTED -> {
                lines.add(new Line(Deeds.STRONG_KILLS, Deeds.of(player, Deeds.STRONG_KILLS), e.dreadStrongKills));
                lines.add(new Line(Deeds.CONSTRUCT_KILLS, Deeds.of(player, Deeds.CONSTRUCT_KILLS), e.dreadConstructKills));
                lines.add(new Line(Deeds.RITUAL, Deeds.of(player, Deeds.RITUAL), e.dreadRitualPieces));
            }
            case DREAD -> {
                lines.add(new Line(Deeds.CONSTRUCT_KILLS, Deeds.of(player, Deeds.CONSTRUCT_KILLS), e.lordConstructKills));
                lines.add(new Line(Deeds.INTERCEPTED, Deeds.of(player, Deeds.INTERCEPTED), e.lordIntercepted));
            }
            case LORD -> lines.add(new Line(Deeds.VETERANS, Deeds.of(player, Deeds.VETERANS), e.sovereignVeterans));
            default -> { }
        }
        if (ArmorSkills.armorer(player).isEmpty()) {
            Config.Armorer a = Config.get().armorer;
            lines.add(new Line("armorer." + Deeds.FORGED, Deeds.of(player, Deeds.FORGED), a.needForged));
            lines.add(new Line("armorer." + Deeds.COMMANDED, Deeds.of(player, Deeds.COMMANDED), a.needCommanded));
        }
        lines.add(new Line(Deeds.WORN, Deeds.of(player, Deeds.WORN), 0));
        return lines;
    }

    /** Tells a player its account in chat. */
    public static void tell(ServerPlayer player) {
        Stage stage = T.stage(player);
        if (stage == null) {
            player.sendSystemMessage(Component.translatable("psycho_living_armor.rite.cannot.not_armor").withStyle(ChatFormatting.RED));
            return;
        }
        player.sendSystemMessage(Component.translatable("psycho_living_armor.progress.title", Component.translatable("psycho_living_armor.race." + stage.id)).withStyle(ChatFormatting.GOLD));
        for (Line line : account(player)) {
            MutableComponent text = line.wanted() > 0
                    ? Component.translatable("psycho_living_armor.progress." + line.key(), (long) Math.min(line.done(), line.wanted()), (long) Math.ceil(line.wanted()))
                    : Component.translatable("psycho_living_armor.progress." + line.key(), (long) line.done());
            boolean met = line.wanted() > 0 && line.done() >= line.wanted();
            player.sendSystemMessage(Component.literal(met ? " ✔ " : " • ").append(text).withStyle(met ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }
        if (stage == Stage.ENCHANTED && Deeds.of(player, Deeds.RITUAL) < Config.get().evolving.dreadRitualPieces) {
            player.sendSystemMessage(Component.translatable("psycho_living_armor.progress.offer")
                    .withStyle(style -> style.withColor(ChatFormatting.LIGHT_PURPLE)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/livingarmor offer"))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("psycho_living_armor.progress.offer.hover")))));
        }
        if (zavi.livingarmor.skill.Ultimates.cannotAscend(player) == null) {
            player.sendSystemMessage(Component.translatable("psycho_living_armor.progress.ascend")
                    .withStyle(style -> style.withColor(ChatFormatting.GOLD).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/livingarmor ascend"))));
        }
        player.sendSystemMessage(Component.translatable("psycho_living_armor.progress.ep").withStyle(ChatFormatting.DARK_GRAY));
    }
}
