package zavi.skillextras.tensura.armor;

import io.github.manasmods.manascore.race.api.ManasRace;
import io.github.manasmods.manascore.race.api.ManasRaceInstance;
import io.github.manasmods.manascore.skill.api.ManasSkill;
import io.github.manasmods.tensura.config.race.RaceConfig;
import io.github.manasmods.tensura.race.template.DefaultRace;
import io.github.manasmods.tensura.race.template.EvolutionRequirement;
import io.github.manasmods.tensura.registry.skill.CommonSkills;
import io.github.manasmods.tensura.registry.skill.IntrinsicSkills;
import io.github.manasmods.tensura.registry.skill.ResistanceSkills;
import io.github.manasmods.tensura.util.ObjectSelectionHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import zavi.skillextras.ArmorLink;
import zavi.skillextras.Config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Living Armor race and its five evolutions: one class, six races,
 * told apart by the name they are registered under.
 *
 * <pre>
 * living_armor ─┬─ guardian_armor ─ fortress_armor ─┐
 *               └─ cursed_armor ─── berserker_armor ─┴─ sovereign_armor
 * </pre>
 *
 * Its race ability (Tensura's race ability key) is the wearing itself:
 * looking at a player and pressing it asks them to wear you; pressing it
 * while worn steps out. What the wearer gets, what it costs and each
 * form's own body are numbers in the settings (Config.ArmorForm).
 */
public class ArmorRace extends DefaultRace {
    static final String WORN_SECONDS = "wornSeconds";

    private final String form;
    private final RaceConfig.Default body;

    public ArmorRace(String form) {
        super(form.equals("living_armor") ? Difficulty.HARD : Difficulty.INTERMEDIATE);
        this.form = form;
        this.body = body(settings());
        this.applyDefaultAttributeModifiers();
        // The armour's own plate: what its wearer's armour is a share of.
        Config.ArmorForm f = settings();
        this.addAttributeModifier(Attributes.ARMOR, DEFAULT_RACE_ID, f.ownArmor, AttributeModifier.Operation.ADD_VALUE);
        this.addAttributeModifier(Attributes.ARMOR_TOUGHNESS, DEFAULT_RACE_ID, f.ownToughness, AttributeModifier.Operation.ADD_VALUE);
    }

    public String form() {
        return form;
    }

    public Config.ArmorForm settings() {
        return Config.get().armorForms().get(form);
    }

    /** What this form does for its wearer, as the settings have it now. */
    public ArmorLink.Form worn() {
        return ArmorLink.Form.of(form, settings());
    }

    @Override
    public RaceConfig.Default getDefaultConfig() {
        return body;
    }

    /** The form's own body, in the shape Tensura reads a race's numbers from. */
    private static RaceConfig.Default body(Config.ArmorForm f) {
        return new RaceConfig.Default() {
            @Override public double getMinAura() { return f.minAura; }
            @Override public double getMaxAura() { return f.maxAura; }
            @Override public double getMinMagicule() { return f.minMagicule; }
            @Override public double getMaxMagicule() { return f.maxMagicule; }
            @Override public double getSize() { return 0; }
            @Override public double getMaxHealth() { return f.ownHealth; }
            @Override public double getMaxSpiritualHealth() { return f.ownHealth * 2; }
            @Override public double getAttack() { return f.ownAttack; }
            @Override public double getAttackSpeed() { return 0; }
            @Override public double getKnockbackResistance() { return f.ownKnockbackResistance; }
            @Override public double getMovementSpeed() { return f.ownSpeed; }
            @Override public double getSwimSpeed() { return -0.2; }   // armour sinks
        };
    }

    // ---- the tree ----

    private static ManasRace race(String form) {
        return ArmorRaces.BY_FORM.get(form).get();
    }

    @Override
    public List<ManasRace> getNextEvolutions(ManasRaceInstance instance, LivingEntity entity) {
        return switch (form) {
            case "living_armor" -> List.of(race("guardian_armor"), race("cursed_armor"));
            case "guardian_armor" -> List.of(race("fortress_armor"));
            case "cursed_armor" -> List.of(race("berserker_armor"));
            case "fortress_armor", "berserker_armor" -> List.of(race("sovereign_armor"));
            default -> List.of();
        };
    }

    @Override
    public List<ManasRace> getPreviousEvolutions(ManasRaceInstance instance, LivingEntity entity) {
        return switch (form) {
            case "guardian_armor", "cursed_armor" -> List.of(race("living_armor"));
            case "fortress_armor" -> List.of(race("guardian_armor"));
            case "berserker_armor" -> List.of(race("cursed_armor"));
            case "sovereign_armor" -> List.of(race("fortress_armor"), race("berserker_armor"));
            default -> List.of();
        };
    }

    @Override
    public ManasRace getDefaultEvolution(ManasRaceInstance instance, LivingEntity entity) {
        List<ManasRace> next = getNextEvolutions(instance, entity);
        return next.isEmpty() ? null : next.get(0);
    }

    /** What it takes to become this form: enough EP and enough time spent worn; the last form also needs an awakening. */
    @Override
    public Map<EvolutionRequirement, Float> getEvolutionRequirements(ManasRaceInstance previous, LivingEntity entity) {
        Config.ArmorForm f = settings();
        Map<EvolutionRequirement, Float> needs = new LinkedHashMap<>();
        boolean last = form.equals("sovereign_armor");
        needs.put(new EvolutionRequirement.EPRequirement(Math.max(1, f.evolveEP)), last ? 40f : 60f);
        needs.put(new WornRequirement(f.evolveWornMinutes), last ? 30f : 40f);
        if (last) {
            needs.put(new EvolutionRequirement.AwakenRequirement(), 30f);
        }
        return needs;
    }

    /** "Spend so many minutes worn by another player", counted over the armour's whole life. */
    static final class WornRequirement extends EvolutionRequirement {
        private final double minutes;

        WornRequirement(double minutes) {
            this.minutes = minutes;
        }

        @Override
        public float getProgress(ManasRaceInstance instance, LivingEntity entity) {
            if (minutes <= 0) {
                return 1f;
            }
            return (float) Math.min(1.0, wornSeconds(instance) / (minutes * 60.0));
        }

        @Override
        public Component getRequirementComponent(ManasRaceInstance instance, LivingEntity entity) {
            return Component.translatable("tensura_skill_extras.evolution.worn", (int) Math.min(minutes, wornSeconds(instance) / 60), (int) Math.ceil(minutes));
        }
    }

    static int wornSeconds(ManasRaceInstance instance) {
        return instance.getTag() == null ? 0 : instance.getTag().getInt(WORN_SECONDS);
    }

    // ---- what it is born with ----

    @Override
    public List<ManasSkill> getIntrinsicSkills(ManasRaceInstance instance, LivingEntity entity) {
        List<ManasSkill> skills = new ArrayList<>();
        skills.add(IntrinsicSkills.BODY_ARMOR.get());
        switch (form) {
            case "guardian_armor", "fortress_armor", "sovereign_armor" -> skills.add(ResistanceSkills.PHYSICAL_ATTACK_RESISTANCE.get());
            case "cursed_armor", "berserker_armor" -> skills.add(CommonSkills.STRENGTH.get());
            default -> { }
        }
        if (form.equals("sovereign_armor")) {
            skills.add(CommonSkills.STRENGTH.get());
        }
        return skills;
    }

    // ---- the race ability: be worn ----

    @Override
    public void onActivateAbility(ManasRaceInstance instance, LivingEntity entity) {
        if (!(entity instanceof ServerPlayer armor)) {
            return;
        }
        if (ArmorLink.unequip(armor.getUUID(), ArmorLink.End.LEFT)) {
            return;
        }
        Player target = ObjectSelectionHelper.getTargetingEntity(Player.class, armor, Config.get().armorRange, 0.2, false);
        if (!(target instanceof ServerPlayer wearer)) {
            armor.displayClientMessage(Component.translatable("tensura_skill_extras.armor.look_at_player").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (ArmorEnergy.magicule(armor) <= ArmorEnergy.share(armor, settings().magiculeDrainPercent)) {
            armor.displayClientMessage(Component.translatable("tensura_skill_extras.armor.no_magicules").withStyle(ChatFormatting.RED), true);
            return;
        }
        String no = ArmorLink.request(armor, wearer, worn());
        if (no != null) {
            armor.displayClientMessage(Component.translatable(no, wearer.getDisplayName()).withStyle(ChatFormatting.RED), true);
        }
    }
}
