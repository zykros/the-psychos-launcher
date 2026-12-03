package zavi.skillextras.tensura.armor;

import dev.architectury.registry.registries.RegistrySupplier;
import io.github.manasmods.manascore.race.api.ManasRaceInstance;
import io.github.manasmods.manascore.race.api.RaceAPI;
import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.manascore.skill.api.Skills;
import io.github.manasmods.manascore.skill.impl.SkillRegistry;
import io.github.manasmods.tensura.ability.SkillHelper;
import io.github.manasmods.tensura.ability.TensuraSkillInstance;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import zavi.skillextras.ArmorLink;
import zavi.skillextras.Config;
import zavi.skillextras.SkillExtras;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The skills only a Living Armor has, and how they are come by: not at
 * birth, but along the way. Every few seconds each armour is looked at,
 * and it learns any skill whose mark it has reached: so much EP, so many
 * times put on, or so long spent worn (the last two are counted on the
 * armour's race by ArmorEnergy). Somebody who is not an armour and has one
 * of these skills, however they came by it, loses it.
 */
public final class ArmorSkills {
    static final String TIMES_WORN = "timesWorn";
    private static final int EVERY_TICKS = 60;
    public static final Map<String, RegistrySupplier<ArmorSupportSkill>> BY_KEY = new LinkedHashMap<>();
    private static boolean broken;

    private ArmorSkills() {}

    public static void init() {
        for (String key : Config.get().armorSkills().keySet()) {
            BY_KEY.put(key, SkillRegistry.SKILLS.register(SkillExtras.id("armor_" + key), () -> new ArmorSupportSkill(key)));
        }
        ArmorLink.progress = ArmorSkills::progress;
    }

    public static void tick(MinecraftServer server) {
        if (broken || server.getTickCount() % EVERY_TICKS != 0) {
            return;
        }
        try {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                check(player);
            }
        } catch (Throwable e) {
            broken = true;
            SkillExtras.LOG.error("The Living Armor's skills could not be handed out with this version of Tensura.", e);
        }
    }

    static int timesWorn(ManasRaceInstance race) {
        return race.getTag() == null ? 0 : race.getTag().getInt(TIMES_WORN);
    }

    /** Whether an armour with this EP, worn this often and this long, has earned the skill. */
    static boolean earned(Config.ArmorSkill s, double ep, int timesWorn, int wornSeconds) {
        return ep >= s.needEP && timesWorn >= s.needTimesWorn && wornSeconds >= s.needWornMinutes * 60;
    }

    /** Gives this player the skills they have earned, if they are an armour; takes these skills from anyone who is not. */
    public static void check(ServerPlayer player) {
        if (!player.isAlive()) {
            return;
        }
        Optional<ArmorRace> armor = ArmorEnergy.armorRace(player);
        Skills skills = SkillAPI.getSkillsFrom(player);
        if (armor.isEmpty()) {
            for (RegistrySupplier<ArmorSupportSkill> skill : BY_KEY.values()) {
                if (skills.getSkill(skill.get()).isPresent()) {
                    skills.forgetSkill(skill.get());
                }
            }
            return;
        }
        ManasRaceInstance race = RaceAPI.getRaceFrom(player).getRace().get();
        double ep = EnergyHelper.getBaseMaxEP(player);
        for (RegistrySupplier<ArmorSupportSkill> supplier : BY_KEY.values()) {
            ArmorSupportSkill skill = supplier.get();
            if (skills.getSkill(skill).isPresent() || !earned(skill.settings(), ep, timesWorn(race), ArmorRace.wornSeconds(race))) {
                continue;
            }
            TensuraSkillInstance instance = new TensuraSkillInstance(skill);
            instance.getOrCreateTag().putBoolean("NoMagiculeCost", true);   // as a race's own skills are given
            if (SkillHelper.learnSkill(player, instance)) {
                race.addIntrinsicSkill(skill);
                race.markDirty();
            }
        }
    }

    /** The armour's switched-on skills that are ready to use. */
    static List<ManasSkillInstance> switchedOn(ServerPlayer armor) {
        List<ManasSkillInstance> on = new ArrayList<>();
        Skills skills = SkillAPI.getSkillsFrom(armor);
        for (RegistrySupplier<ArmorSupportSkill> skill : BY_KEY.values()) {
            Optional<ManasSkillInstance> learnt = skills.getSkill(skill.get());
            if (learnt.isPresent() && learnt.get().isToggled() && learnt.get().getMastery() >= 0) {
                on.add(learnt.get());
            }
        }
        return on;
    }

    /** For /livingarmor progress: what this armour has, and how far it is from the rest. */
    private static List<Component> progress(ServerPlayer player) {
        List<Component> lines = new ArrayList<>();
        if (ArmorEnergy.armorRace(player).isEmpty()) {
            return lines;
        }
        ManasRaceInstance race = RaceAPI.getRaceFrom(player).getRace().get();
        Skills skills = SkillAPI.getSkillsFrom(player);
        long ep = Math.round(EnergyHelper.getBaseMaxEP(player));
        int times = timesWorn(race), minutes = ArmorRace.wornSeconds(race) / 60;
        lines.add(Component.translatable("tensura_skill_extras.armor.progress", ep, times, minutes).withStyle(ChatFormatting.AQUA));
        for (RegistrySupplier<ArmorSupportSkill> supplier : BY_KEY.values()) {
            ArmorSupportSkill skill = supplier.get();
            Config.ArmorSkill s = skill.settings();
            Component need = s.needEP > 0 ? Component.translatable("tensura_skill_extras.armor.need.ep", Math.round(s.needEP))
                    : s.needTimesWorn > 0 ? Component.translatable("tensura_skill_extras.armor.need.times", s.needTimesWorn)
                    : Component.translatable("tensura_skill_extras.armor.need.minutes", Math.round(s.needWornMinutes));
            boolean has = skills.getSkill(skill).isPresent();
            lines.add(Component.literal(has ? " ✔ " : " ✘ ").append(skill.getName()).append(": ").append(need)
                    .withStyle(has ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }
        return lines;
    }
}
