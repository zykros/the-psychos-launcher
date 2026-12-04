package zavi.skillextras.tensura;

import dev.architectury.event.EventResult;
import io.github.manasmods.manascore.config.ConfigRegistry;
import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.manascore.skill.api.Skills;
import io.github.manasmods.tensura.ability.skill.intrinsic.PossessionSkill;
import io.github.manasmods.tensura.config.ability.magic.AspectualMagicConfig;
import io.github.manasmods.tensura.config.ability.skill.IntrinsicSkillConfig;
import io.github.manasmods.tensura.data.TensuraEntityTags;
import io.github.manasmods.tensura.entity.human.CloneEntity;
import io.github.manasmods.tensura.event.TensuraEntityEvents;
import io.github.manasmods.tensura.registry.attribute.TensuraAttributes;
import io.github.manasmods.tensura.registry.entity.HumanEntityTypes;
import io.github.manasmods.tensura.registry.magic.AspectualMagics;
import io.github.manasmods.tensura.registry.skill.IntrinsicSkills;
import io.github.manasmods.tensura.storage.TensuraStorages;
import io.github.manasmods.tensura.storage.ep.IExistence;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import zavi.skillextras.Config;
import zavi.skillextras.PossessionDuel;
import zavi.skillextras.SkillExtras;

import java.util.Optional;

/**
 * Which mobs a daemon's Possession may take, and how, by the owner's rule.
 *
 * Tensura's own rule lets a mob be taken when it is nearly dead, or when
 * its EP is under a quarter of the player's. For a Lesser Daemon that
 * quarter is about 2,000 EP, which nearly only the ordinary game's mobs
 * are under: that is why Tensura's mobs and ours could not be possessed.
 *
 * Ours, by the mob's EP against the player's (Band):
 *   a boss, or over possessionBattleUpTo times: never;
 *   under possessionInstantBelow times: at once, as Tensura does it;
 *   between: a battle of wills in turns (PossessionDuel), and only the
 *   winner of it possesses.
 *
 * How it is hooked. Tensura's EP limit is raised to the top of our range
 * (in memory, each second, never written to its file), so that its own
 * check lets the press through. Tensura then asks every add-on before a
 * possession happens (its POSSESSION_EVENT), and there we say yes, no, or
 * "no, fight for it". A won battle calls Tensura's own possess, which
 * asks again: that one time the answer is yes ("winning").
 *
 * Players, a daemon's own left body and bone golems are left to Tensura's
 * rules, and so are the spirits and daemons Tensura says have no body.
 */
public final class Possession {
    public enum Band { TENSURAS, INSTANT, DUEL, TOO_STRONG, BOSS }

    private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("c", "bosses"));
    /** The mob a won battle is possessing at this very moment. */
    private static LivingEntity winning;

    private Possession() {}

    static void init() {
        TensuraEntityEvents.POSSESSION_EVENT.register((target, by) -> {
            if (target == winning || !(by instanceof ServerPlayer player)) {
                return EventResult.pass();
            }
            switch (band(target, player)) {
                case BOSS -> player.displayClientMessage(Component.translatable("tensura_skill_extras.possession.boss").withStyle(ChatFormatting.RED), true);
                case TOO_STRONG -> player.displayClientMessage(Component.translatable("tensura_skill_extras.possession.stronger",
                        trim(Config.get().possessionBattleUpTo)).withStyle(ChatFormatting.RED), true);
                case DUEL -> {
                    if (PossessionDuel.start(player, target, ratio(target, player), player.getRandom(), OUTCOME) != null) {
                        player.sendSystemMessage(Component.translatable("tensura_skill_extras.possession.battle", target.getDisplayName()).withStyle(ChatFormatting.LIGHT_PURPLE));
                    }
                }
                default -> {
                    return EventResult.pass();
                }
            }
            return EventResult.interruptFalse();
        });
    }

    private static String trim(double number) {
        return number == Math.rint(number) ? String.valueOf((long) number) : String.valueOf(number);
    }

    /** Once a second: Tensura's own EP limit is kept at the top of our range. */
    public static void second() {
        double top = Config.get().possessionBattleUpTo;
        if (top <= 0) {
            return;
        }
        IntrinsicSkillConfig skill = ConfigRegistry.getConfig(IntrinsicSkillConfig.class);
        if (skill != null) {
            skill.Possession.epMultiplier = top;
        }
        AspectualMagicConfig magic = ConfigRegistry.getConfig(AspectualMagicConfig.class);
        if (magic != null) {
            magic.Possession.epMultiplier = top;
        }
    }

    public static boolean boss(LivingEntity target) {
        return target.getType().is(BOSSES) || target.getType().is(TensuraEntityTags.HERO_BOSS) || target.getType().is(TensuraEntityTags.NO_POSSESSION);
    }

    /** The mob's EP over the player's. A drained mob counts at its full EP. */
    public static double ratio(LivingEntity target, Player player) {
        double theirs = Math.max(EnergyHelper.getMaxEP(target), TensuraStorages.getExistenceFrom(target).getEP());
        return theirs / Math.max(1, EnergyHelper.getMaxEP(player));
    }

    public static Band band(LivingEntity target, Player player) {
        Config config = Config.get();
        if (config.possessionBattleUpTo <= 0 || player.isCreative() || target instanceof Player || target instanceof CloneEntity
                || target.getType().equals(HumanEntityTypes.BONE_GOLEM.get())) {
            return Band.TENSURAS;
        }
        if (boss(target)) {
            return Band.BOSS;
        }
        double ratio = ratio(target, player);
        if (ratio < config.possessionInstantBelow) {
            return Band.INSTANT;
        }
        return ratio <= config.possessionBattleUpTo ? Band.DUEL : Band.TOO_STRONG;
    }

    /** The player's Possession: the skill if they have it, else the magic. */
    private static Optional<ManasSkillInstance> instance(Player player, boolean magic) {
        Skills skills = SkillAPI.getSkillsFrom(player);
        return magic ? skills.getSkill(AspectualMagics.POSSESSION.get()) : skills.getSkill(IntrinsicSkills.POSSESSION.get());
    }

    public static final PossessionDuel.Outcome OUTCOME = new PossessionDuel.Outcome() {
        @Override
        public void won(ServerPlayer player, LivingEntity mob) {
            IExistence existence = TensuraStorages.getExistenceFrom(player);
            Optional<ManasSkillInstance> with = instance(player, false).or(() -> instance(player, true));
            if (with.isEmpty() || !existence.isSpiritualForm() || !mob.isAlive()) {
                SkillExtras.LOG.warn("{} won a possession battle but can no longer possess (no skill, or back in a body).", player.getScoreboardName());
                return;
            }
            IntrinsicSkillConfig.Possession limits = ConfigRegistry.getConfig(IntrinsicSkillConfig.class).Possession;
            winning = mob;
            try {
                PossessionSkill.possess(with.get(), player, existence, mob, limits.maxAttack, limits.maxHealth);
            } finally {
                winning = null;
            }
        }

        @Override
        public void lost(ServerPlayer player, LivingEntity mob, boolean fled) {
            Config config = Config.get();
            double share = config.possessionLossPercent / 100;
            IExistence existence = TensuraStorages.getExistenceFrom(player);
            // never to nothing: Tensura puts a player with no magicules to sleep, and one with no spiritual health dies
            double magicule = existence.getMagicule();
            existence.setMagicule(Math.max(Math.min(magicule, 1), magicule - EnergyHelper.getMaxMagicule(player) * share));
            double spirit = existence.getSpiritualHealth();
            existence.setSpiritualHealth(Math.max(Math.min(spirit, 1), spirit - player.getAttributeValue(TensuraAttributes.MAX_SPIRITUAL_HEALTH) * share));
            existence.markDirty();
            if (config.possessionCooldownSeconds > 0) {
                instance(player, false).ifPresent(i -> i.setCoolDowns(config.possessionCooldownSeconds));
                instance(player, true).ifPresent(i -> i.setCoolDowns(config.possessionCooldownSeconds));
            }
            if (mob instanceof Mob angry && mob.isAlive()) {
                angry.setTarget(player);
            }
            player.sendSystemMessage(Component.translatable("tensura_skill_extras.possession.lost", config.possessionCooldownSeconds).withStyle(ChatFormatting.RED));
        }
    };
}
