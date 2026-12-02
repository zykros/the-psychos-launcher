package zavi.skillextras.tensura;

import io.github.manasmods.manascore.race.api.ManasRaceInstance;
import io.github.manasmods.manascore.race.api.RaceAPI;
import io.github.manasmods.manascore.skill.api.ManasSkill;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.manascore.skill.api.Skills;
import io.github.manasmods.tensura.ability.SkillHelper;
import io.github.manasmods.tensura.ability.TensuraSkillInstance;
import io.github.manasmods.tensura.race.slime.SlimeRace;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import zavi.skillextras.SkillExtras;

import java.util.Optional;

/**
 * Keeps this mod's skills with slimes and with nobody else.
 *
 * Tensura decides what a race is born with inside each race's own code,
 * which another mod cannot add to without rewriting it. So every few
 * seconds each player is looked at instead: a slime (the plain Slime or any
 * of its evolutions, which are all built on it) who lacks a skill is given
 * it, the way Tensura gives a race's own skills; anyone else who has one,
 * however they came by it, loses it.
 */
public final class SlimeOnly {
    private static final int EVERY_TICKS = 60;
    private static boolean broken;

    private SlimeOnly() {}

    static void tick(MinecraftServer server) {
        if (broken || server.getTickCount() % EVERY_TICKS != 0) {
            return;
        }
        try {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                check(player);
            }
        } catch (Throwable e) {
            // A Tensura that has changed underneath us: say so once, and leave players' skills alone.
            broken = true;
            SkillExtras.LOG.error("Tensura Skill Extras could not check players' races with this version of Tensura; its skills will not be handed out.", e);
        }
    }

    public static void check(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        Optional<ManasRaceInstance> race = RaceAPI.getRaceFrom(player).getRace();
        boolean slime = race.isPresent() && race.get().getRace() instanceof SlimeRace;
        Skills skills = SkillAPI.getSkillsFrom(player);
        for (ManasSkill skill : TensuraHook.skills()) {
            boolean has = skills.getSkill(skill).isPresent();
            if (slime && !has) {
                // As TensuraRace.learnIntrinsicSkills does for a race's own skills.
                TensuraSkillInstance instance = new TensuraSkillInstance(skill);
                if (instance.canBeToggled(player)) {
                    instance.setToggled(true);
                }
                instance.getOrCreateTag().putBoolean("NoMagiculeCost", true);
                if (SkillHelper.learnSkill(player, instance)) {
                    if (instance.isToggled()) {
                        instance.onToggleOn(player);
                    }
                    race.get().addIntrinsicSkill(skill);
                    race.get().markDirty();
                }
            } else if (!slime && has) {
                skills.forgetSkill(skill);
            }
        }
    }
}
