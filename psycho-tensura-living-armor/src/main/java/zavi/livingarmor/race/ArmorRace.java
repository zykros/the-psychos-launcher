package zavi.livingarmor.race;

import io.github.manasmods.manascore.race.api.ManasRace;
import io.github.manasmods.manascore.race.api.ManasRaceInstance;
import io.github.manasmods.manascore.skill.api.ManasSkill;
import io.github.manasmods.tensura.config.race.RaceConfig;
import io.github.manasmods.tensura.race.template.DefaultRace;
import io.github.manasmods.tensura.race.template.EvolutionRequirement;
import io.github.manasmods.tensura.registry.attribute.TensuraAttributes;
import io.github.manasmods.tensura.registry.skill.ResistanceSkills;
import io.github.manasmods.tensura.storage.Alignment;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.vessel.Vessel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Living Armor and what it becomes: one class, seven races, told
 * apart by the stage each is registered for.
 *
 * <pre>
 * Living Armor - Enchanted Armor - Dread Armor - Arcane Armor Lord - Sovereign Armor
 *                                                  awakened as a True Demon Lord: Abyssal Armor Sovereign
 *                                                  awakened as a True Hero:       Celestial Armor Sovereign
 * </pre>
 *
 * The awakening itself is Tensura's, with all its own demands (the seed
 * and the souls, or the egg and the fight). Tensura asks a race for one
 * thing to become on awakening, whichever road it is; which road it is
 * this time is heard from Tensura's awakening event (see Races).
 */
public class ArmorRace extends DefaultRace {
    public final Stage stage;
    private final RaceConfig.Default body;

    public ArmorRace(Stage stage) {
        super(stage == Stage.LIVING ? Difficulty.HARD : Difficulty.INTERMEDIATE);
        this.stage = stage;
        this.body = body(stage.numbers());
        this.applyDefaultAttributeModifiers();
        double regeneration = stage.numbers().magiculeRegeneration;
        if (regeneration != 0) {
            this.addAttributeModifier(TensuraAttributes.MAGICULE_REGENERATION_MULTIPLIER, DEFAULT_RACE_ID, regeneration, AttributeModifier.Operation.ADD_VALUE);
        }
    }

    @Override
    public RaceConfig.Default getDefaultConfig() {
        return body;
    }

    private static RaceConfig.Default body(Config.StageNumbers n) {
        return new RaceConfig.Default() {
            @Override public double getMinAura() { return n.minAura; }
            @Override public double getMaxAura() { return n.maxAura; }
            @Override public double getMinMagicule() { return n.minMagicule; }
            @Override public double getMaxMagicule() { return n.maxMagicule; }
            @Override public double getSize() { return 0; }
            @Override public double getMaxHealth() { return n.health; }
            @Override public double getMaxSpiritualHealth() { return n.spiritualHealth; }
            @Override public double getAttack() { return n.attack; }
            @Override public double getAttackSpeed() { return 0; }
            @Override public double getKnockbackResistance() { return n.knockbackResistance; }
            @Override public double getMovementSpeed() { return n.speed; }
            @Override public double getSwimSpeed() { return -0.2; }   // armor sinks
        };
    }

    /** Neither holy nor a monster of the dark: a spirit in steel may take either road to awakening. It needs no air and no food. */
    @Override
    public Alignment getAlignment() {
        return Alignment.CHAOS;
    }

    // ---- the tree ----

    private static ManasRace race(Stage stage) {
        return Races.of(stage);
    }

    @Override
    public List<ManasRace> getNextEvolutions(ManasRaceInstance instance, LivingEntity entity) {
        return switch (stage) {
            case LIVING -> List.of(race(Stage.ENCHANTED));
            case ENCHANTED -> List.of(race(Stage.DREAD));
            case DREAD -> List.of(race(Stage.LORD));
            case LORD -> List.of(race(Stage.SOVEREIGN));
            case SOVEREIGN -> {
                // one who has awakened is shown only its own road
                var existence = zavi.livingarmor.T.existence(entity);
                if (existence.isTrueHero()) {
                    yield List.of(race(Stage.CELESTIAL));
                }
                if (existence.isTrueDemonLord()) {
                    yield List.of(race(Stage.ABYSSAL));
                }
                yield List.of(race(Stage.ABYSSAL), race(Stage.CELESTIAL));
            }
            default -> List.of();
        };
    }

    @Override
    public List<ManasRace> getPreviousEvolutions(ManasRaceInstance instance, LivingEntity entity) {
        return switch (stage) {
            case LIVING -> List.of();
            case ENCHANTED -> List.of(race(Stage.LIVING));
            case DREAD -> List.of(race(Stage.ENCHANTED));
            case LORD -> List.of(race(Stage.DREAD));
            case SOVEREIGN -> List.of(race(Stage.LORD));
            default -> List.of(race(Stage.SOVEREIGN));
        };
    }

    @Override
    public ManasRace getDefaultEvolution(ManasRaceInstance instance, LivingEntity entity) {
        return switch (stage) {
            case SOVEREIGN -> null;   // only an awakening leads on from here
            case ABYSSAL, CELESTIAL -> null;
            default -> getNextEvolutions(instance, entity).get(0);
        };
    }

    /** What an awakening makes of this spirit: of a Sovereign Armor the dark sovereign for a True Demon Lord and the bright one for a True Hero. */
    @Override
    public ManasRace getAwakeningEvolution(ManasRaceInstance instance, LivingEntity entity) {
        if (stage.awakened()) {
            return null;
        }
        if (stage != Stage.SOVEREIGN) {
            // awakened before its time: the awakening carries it to the Sovereign, and the last step is then open to it
            return race(Stage.SOVEREIGN);
        }
        return race(Races.awakeningAsHero(entity) ? Stage.CELESTIAL : Stage.ABYSSAL);
    }

    /** What becoming THIS stage takes. */
    @Override
    public Map<EvolutionRequirement, Float> getEvolutionRequirements(ManasRaceInstance previous, LivingEntity entity) {
        Map<EvolutionRequirement, Float> needs = new LinkedHashMap<>();
        Config.Evolving e = Config.get().evolving;
        double ep = Math.max(1, stage.numbers().evolveEP);
        switch (stage) {
            case ENCHANTED -> {
                needs.put(new EvolutionRequirement.EPRequirement(ep), 40f);
                needs.put(new Deeds.Need(Deeds.FOUGHT, e.enchantedDamageDealt, "fought"), 20f);
                needs.put(new Deeds.Need(Deeds.PROTECTED, e.enchantedProtected, "protected"), 20f);
                needs.put(new Deeds.Need(Deeds.COMMANDED, e.enchantedCommanded, "commanded"), 20f);
            }
            case DREAD -> {
                needs.put(new EvolutionRequirement.EPRequirement(ep), 40f);
                needs.put(new Deeds.Need(Deeds.STRONG_KILLS, e.dreadStrongKills, "strong_kills"), 20f);
                needs.put(new Deeds.Need(Deeds.CONSTRUCT_KILLS, e.dreadConstructKills, "construct_kills"), 20f);
                needs.put(new Deeds.Need(Deeds.RITUAL, e.dreadRitualPieces, "ritual"), 20f);
            }
            case LORD -> {
                needs.put(new EvolutionRequirement.EPRequirement(ep), 50f);
                needs.put(new Deeds.Need(Deeds.CONSTRUCT_KILLS, e.lordConstructKills, "construct_kills"), 25f);
                needs.put(new Deeds.Need(Deeds.INTERCEPTED, e.lordIntercepted, "intercepted"), 25f);
            }
            case SOVEREIGN -> {
                needs.put(new EvolutionRequirement.EPRequirement(ep), 50f);
                needs.put(new EvolutionRequirement.BossRequirement(e.sovereignBosses), 25f);
                needs.put(new Deeds.Need(Deeds.VETERANS, e.sovereignVeterans, "veterans"), 25f);
            }
            case ABYSSAL, CELESTIAL -> needs.put(new EvolutionRequirement.AwakenRequirement(), 100f);
            default -> needs.put(new EvolutionRequirement.EPRequirement(ep), 100f);
        }
        return needs;
    }

    // ---- what it is born with ----

    @Override
    public List<ManasSkill> getIntrinsicSkills(ManasRaceInstance instance, LivingEntity entity) {
        List<ManasSkill> skills = new ArrayList<>();
        skills.add(ResistanceSkills.POISON_RESISTANCE.get());
        if (stage.atLeast(Stage.ENCHANTED)) {
            skills.add(ResistanceSkills.ABNORMAL_CONDITION_RESISTANCE.get());
        }
        if (stage.atLeast(Stage.DREAD)) {
            skills.add(ResistanceSkills.SPIRITUAL_ATTACK_RESISTANCE.get());
        }
        if (stage.atLeast(Stage.LORD)) {
            skills.add(ResistanceSkills.MAGIC_RESISTANCE.get());
        }
        skills.addAll(Races.skills(stage));
        return skills;
    }

    @Override
    public void onRaceSet(ManasRaceInstance instance, LivingEntity entity) {
        super.onRaceSet(instance, entity);
        if (entity instanceof ServerPlayer player) {
            Vessel.arrived(player, stage);
            zavi.livingarmor.Sounds.at(player, "evolve", 1f, 1f);
        }
    }

    @Override
    public void onRespawn(ManasRaceInstance instance, ServerPlayer owner, boolean conqueredEnd) {
        super.onRespawn(instance, owner, conqueredEnd);
        Vessel.respawned(owner, stage);
    }
}
