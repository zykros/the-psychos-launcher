package zavi.skillextras.tensura;

import dev.architectury.registry.registries.RegistrySupplier;
import io.github.manasmods.manascore.config.ConfigRegistry;
import io.github.manasmods.manascore.race.api.ManasRace;
import io.github.manasmods.manascore.race.api.ManasRaceInstance;
import io.github.manasmods.manascore.race.api.RaceAPI;
import io.github.manasmods.manascore.race.impl.RaceRegistry;
import io.github.manasmods.tensura.config.ReincarnationConfig;
import io.github.manasmods.tensura.config.race.RaceConfig;
import io.github.manasmods.tensura.race.template.DefaultRace;
import io.github.manasmods.tensura.registry.race.TensuraRaces;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import zavi.skillextras.SkillExtras;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What is left of the Living Armor, which was part of this mod up to 1.6.0
 * and is now a mod of its own (Psycho Tensura Living Armor).
 *
 * Its six races are still registered, empty, for one reason: Tensura
 * cannot load a player whose saved race no longer exists (the player is
 * thrown out as they join, every time). So a player saved as one of them
 * loads, and is then made a human, told so, and put back into the game
 * mode they were in if they were saved while being worn. Nobody can
 * choose these races any more: they are taken off Tensura's race lists.
 */
public final class Retired {
    public static final List<String> FORMS = List.of("living_armor", "guardian_armor", "fortress_armor", "cursed_armor", "berserker_armor", "sovereign_armor");
    public static final Map<String, RegistrySupplier<ManasRace>> RACES = new LinkedHashMap<>();
    private static final String WORN = "tensura_skill_extras_worn_";
    private static boolean broken;

    private Retired() {}

    /** An empty race with a human's numbers. */
    static class Race extends DefaultRace {
        private final RaceConfig.Default body = new RaceConfig.Default() {
            @Override public double getMinAura() { return 100; }
            @Override public double getMaxAura() { return 100; }
            @Override public double getMinMagicule() { return 100; }
            @Override public double getMaxMagicule() { return 100; }
            @Override public double getSize() { return 0; }
            @Override public double getMaxHealth() { return 20; }
            @Override public double getMaxSpiritualHealth() { return 40; }
            @Override public double getAttack() { return 1; }
            @Override public double getAttackSpeed() { return 0; }
            @Override public double getKnockbackResistance() { return 0; }
            @Override public double getMovementSpeed() { return 0.1; }
            @Override public double getSwimSpeed() { return 0; }
        };

        Race() {
            super(Difficulty.INTERMEDIATE);
        }

        @Override
        public RaceConfig.Default getDefaultConfig() {
            return body;
        }
    }

    static void init() {
        for (String form : FORMS) {
            RACES.put(form, RaceRegistry.RACES.register(SkillExtras.id(form), Race::new));
        }
        try {
            offTheLists();
        } catch (RuntimeException e) {
            SkillExtras.LOG.error("Could not take the old Living Armor off Tensura's race selection lists. Take tensura_skill_extras:living_armor out of tensura/reincarnation_config by hand.", e);
        }
    }

    /** 1.3.0 put the old race on Tensura's six race lists, in Tensura's own settings file: it comes off again. */
    private static void offTheLists() {
        ReincarnationConfig tensura = ConfigRegistry.getConfig(ReincarnationConfig.class);
        if (tensura == null) {
            return;
        }
        ReincarnationConfig.Races lists = tensura.Races;
        int before = size(lists);
        lists.startingRaces = without(lists.startingRaces);
        lists.randomRaces = without(lists.randomRaces);
        lists.reincarnationRaces = without(lists.reincarnationRaces);
        lists.reincarnationRandomRaces = without(lists.reincarnationRandomRaces);
        lists.reincarnationRacesMastered = without(lists.reincarnationRacesMastered);
        lists.reincarnationRandomRacesMastered = without(lists.reincarnationRandomRacesMastered);
        if (size(lists) != before) {
            tensura.save();
            SkillExtras.LOG.info("Tensura Skill Extras: the old Living Armor is no longer on Tensura's race selection screen.");
        }
    }

    private static int size(ReincarnationConfig.Races lists) {
        return lists.startingRaces.size() + lists.randomRaces.size() + lists.reincarnationRaces.size() + lists.reincarnationRandomRaces.size()
                + lists.reincarnationRacesMastered.size() + lists.reincarnationRandomRacesMastered.size();
    }

    private static List<String> without(List<String> list) {
        List<String> shorter = new ArrayList<>(list);
        shorter.removeIf(id -> id.startsWith(SkillExtras.MOD_ID + ":"));
        return shorter;
    }

    static void tick(MinecraftServer server) {
        if (broken || server.getTickCount() % 60 != 0) {
            return;
        }
        try {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                check(player);
            }
        } catch (Throwable e) {
            broken = true;
            SkillExtras.LOG.error("Tensura Skill Extras could not move players off the old Living Armor race with this version of Tensura. An operator can do it: /tensura edit race <player> set tensura:human true", e);
        }
    }

    /** True when the player was one of the old races and has been made a human. */
    public static boolean check(ServerPlayer player) {
        for (String tag : List.copyOf(player.getTags())) {
            if (tag.startsWith(WORN)) {
                // saved while being worn, as a spectator inside its wearer
                player.removeTag(tag);
                GameType mode = GameType.byName(tag.substring(WORN.length()), GameType.SURVIVAL);
                player.setCamera(player);
                player.setGameMode(mode == GameType.SPECTATOR ? GameType.SURVIVAL : mode);
            }
        }
        Optional<ManasRaceInstance> race = RaceAPI.getRaceFrom(player).getRace();
        if (race.isEmpty() || !(race.get().getRace() instanceof Race)) {
            return false;
        }
        RaceAPI.getRaceFrom(player).setRace(TensuraRaces.HUMAN.get(), false);
        player.sendSystemMessage(Component.translatable("tensura_skill_extras.retired").withStyle(ChatFormatting.YELLOW));
        return true;
    }
}
