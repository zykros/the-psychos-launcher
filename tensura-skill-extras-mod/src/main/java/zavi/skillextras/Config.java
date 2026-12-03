package zavi.skillextras;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The mod's settings, kept in config/tensura_skill_extras.json on the
 * server so the host can tune the skills without touching the mod. The
 * file is written with these defaults the first time the server starts.
 */
public class Config {
    /**
     * Which version of the mod's settings this file was written for. 2 (mod 1.1.0) made Aura Pressure
     * slower and its cost a plain number, and Energy Regeneration a percentage: a file from before that
     * gets the new pace once, and its old cost and bonus settings are dropped. 3 (mod 1.3.0) added the
     * Living Armor race; nothing older needed changing for it.
     */
    public int configVersion = VERSION;
    static final int VERSION = 3;

    // Energy Regeneration
    /** While the skill is on, this percentage of the slime's maximum aura comes back every second, on top of Tensura's own regeneration. */
    public double auraRegenPercent = 5.0;
    /** The same for magicules. */
    public double magiculeRegenPercent = 5.0;
    /** Both percentages are multiplied by this once the skill is mastered. */
    public double masteredRegenMultiplier = 2.0;

    // Aura Pressure
    /** How far the aura reaches the moment it is unleashed, in blocks. */
    public double pressureStartRadius = 3.0;
    /** How far it reaches once fully grown. */
    public double pressureMaxRadius = 12.0;
    /** How long the key must be held for the aura to grow to full size. */
    public double pressureGrowSeconds = 30.0;
    /** How long the key must be held before everything inside stands still. */
    public double pressureStopSeconds = 15.0;
    /** How much aura it costs each second when just unleashed: a plain number, whatever the user's maximum. */
    public double pressureCostStart = 10.0;
    /** How much it costs each second at full size. */
    public double pressureCostFull = 30.0;
    /** How long before it can be used again after letting go. */
    public double pressureCooldownSeconds = 10.0;
    /** The same, once the skill is mastered. */
    public double pressureCooldownSecondsMastered = 5.0;

    // Living Armor (the race): equipping onto another player
    /** How near the Living Armor must be to the player it asks to wear it, in blocks. */
    public double armorRange = 5.0;
    /** How long that player has to answer. */
    public double armorRequestSeconds = 30.0;
    /** The armour breaks (is thrown off) when the damage it takes for its wearer leaves it at this much health or less. 4 is two hearts. */
    public double armorBreakHealth = 4.0;
    /** How long a broken armour must wait before it can be worn again. */
    public double armorBreakCooldownSeconds = 60.0;
    /** Set once the race has been added to Tensura's race selection lists, so that removing it there by hand sticks. */
    public boolean armorAddedToRaceList = false;

    /**
     * One form of the Living Armor. The first block is what its wearer gets (a minus is a downside), the
     * second what wearing costs, the third the form's own body and what it takes to evolve into it.
     */
    public static class ArmorForm {
        public double wearerArmor, wearerToughness, wearerHealth, wearerKnockbackResistance, wearerAttack;
        /** Percentages of the wearer's own attack speed, walking speed and jump. */
        public double wearerAttackSpeedPercent, wearerSpeedPercent, wearerJumpPercent;
        /** The wearer is healed by this percentage of the damage they deal. */
        public double wearerLifestealPercent;
        /** A blow that would kill the wearer breaks the armour instead and leaves the wearer alive. */
        public boolean savesWearersLife;

        /** The armour takes this percentage of every hit on its wearer. */
        public double damageSharePercent;
        /** Magicules the armour pays each second while worn. */
        public double magiculeDrain;
        /** Aura the wearer loses each second while wearing it. */
        public double wearerAuraDrain;

        public double minAura, maxAura, minMagicule, maxMagicule;
        /** Added to an ordinary player's 20 health, 1 attack and 0.1 speed. */
        public double ownHealth, ownAttack, ownSpeed, ownKnockbackResistance;
        /** To evolve into this form: this much EP, and this many minutes spent worn in all. */
        public double evolveEP, evolveWornMinutes;

        ArmorForm wearer(double armor, double toughness, double health, double knockback, double attack, double attackSpeed, double speed, double jump, double lifesteal, boolean saves) {
            wearerArmor = armor; wearerToughness = toughness; wearerHealth = health; wearerKnockbackResistance = knockback; wearerAttack = attack;
            wearerAttackSpeedPercent = attackSpeed; wearerSpeedPercent = speed; wearerJumpPercent = jump; wearerLifestealPercent = lifesteal; savesWearersLife = saves;
            return this;
        }

        ArmorForm cost(double share, double drain, double auraDrain) {
            damageSharePercent = share; magiculeDrain = drain; wearerAuraDrain = auraDrain;
            return this;
        }

        ArmorForm body(double aura, double magicule, double health, double attack, double speed, double knockback, double ep, double minutes) {
            minAura = aura; maxAura = aura * 1.5; minMagicule = magicule; maxMagicule = magicule * 1.5;
            ownHealth = health; ownAttack = attack; ownSpeed = speed; ownKnockbackResistance = knockback; evolveEP = ep; evolveWornMinutes = minutes;
            return this;
        }

        void tidy() {
            wearerHealth = clamp(wearerHealth, -18, 1000);
            wearerSpeedPercent = clamp(wearerSpeedPercent, -90, 500);
            wearerJumpPercent = clamp(wearerJumpPercent, -90, 500);
            wearerAttackSpeedPercent = clamp(wearerAttackSpeedPercent, -90, 500);
            wearerLifestealPercent = clamp(wearerLifestealPercent, 0, 100);
            damageSharePercent = clamp(damageSharePercent, 0, 100);
            magiculeDrain = clamp(magiculeDrain, 0, 1e9);
            wearerAuraDrain = clamp(wearerAuraDrain, 0, 1e9);
            minAura = clamp(minAura, 1, 1e9);
            maxAura = clamp(maxAura, minAura, 1e9);
            minMagicule = clamp(minMagicule, 1, 1e9);
            maxMagicule = clamp(maxMagicule, minMagicule, 1e9);
            ownHealth = clamp(ownHealth, -18, 10000);
            evolveEP = clamp(evolveEP, 0, 1e12);
            evolveWornMinutes = clamp(evolveWornMinutes, 0, 1e6);
        }
    }

    //                                              armour tough health knock attack atk%  spd%  jump% steal saves
    public ArmorForm livingArmor = new ArmorForm().wearer(6, 0, 4, 0, 0, 0, -5, 0, 0, false)
            .cost(20, 5, 0).body(200, 1500, 10, 0, -0.01, 0.3, 0, 0);
    public ArmorForm guardianArmor = new ArmorForm().wearer(10, 4, 8, 0.2, 0, 0, -10, 0, 0, false)
            .cost(35, 10, 0).body(1500, 8000, 20, 1, -0.015, 0.5, 10000, 20);
    public ArmorForm fortressArmor = new ArmorForm().wearer(16, 8, 16, 0.6, 0, 0, -20, -20, 0, true)
            .cost(50, 20, 0).body(15000, 80000, 60, 2, -0.02, 0.8, 100000, 60);
    public ArmorForm cursedArmor = new ArmorForm().wearer(4, 0, -4, 0, 3, 10, 0, 0, 0, false)
            .cost(10, 10, 0).body(1500, 8000, 10, 2, 0, 0.3, 10000, 20);
    public ArmorForm berserkerArmor = new ArmorForm().wearer(4, 0, -8, 0, 7, 20, 10, 0, 10, false)
            .cost(10, 20, 5).body(15000, 80000, 30, 4, 0.01, 0.3, 100000, 60);
    public ArmorForm sovereignArmor = new ArmorForm().wearer(16, 8, 16, 0.6, 3, 10, -10, 0, 0, true)
            .cost(30, 40, 0).body(150000, 400000, 120, 5, 0, 0.8, 1000000, 180);

    /**
     * One of the skills only a Living Armor learns. It is a switch; while it is on and the armour is worn
     * it does its good to the wearer and costs magicules every second.
     */
    public static class ArmorSkill {
        /** Magicules each second while it is on and the armour is worn. */
        public double magiculeCost;
        /** How it is learnt: on reaching this much EP, having been put on this many times, or having been worn this many minutes in all. (0 is "not needed".) */
        public double needEP;
        public int needTimesWorn;
        public double needWornMinutes;
        /** How much it does; what the number means is in the README, skill by skill. */
        public double amount, amount2;

        ArmorSkill set(double cost, double ep, int times, double minutes, double amount, double amount2) {
            magiculeCost = cost; needEP = ep; needTimesWorn = times; needWornMinutes = minutes; this.amount = amount; this.amount2 = amount2;
            return this;
        }

        void tidy() {
            magiculeCost = clamp(magiculeCost, 0, 1e9);
            needEP = clamp(needEP, 0, 1e12);
            needTimesWorn = (int) clamp(needTimesWorn, 0, 1e6);
            needWornMinutes = clamp(needWornMinutes, 0, 1e6);
            amount = clamp(amount, 0, 1e6);
            amount2 = clamp(amount2, 0, 1e6);
        }
    }

    /** Reinforce: +amount armour and +amount2 toughness for the wearer. Learnt by EP. */
    public ArmorSkill reinforce = new ArmorSkill().set(5, 2000, 0, 0, 4, 2);
    /** Mend: the wearer gets amount health back every second. Learnt by EP. */
    public ArmorSkill mend = new ArmorSkill().set(10, 10000, 0, 0, 1, 0);
    /** Overdrive: the wearer is amount % faster on foot and amount2 % faster with a weapon. Learnt by EP. */
    public ArmorSkill overdrive = new ArmorSkill().set(15, 50000, 0, 0, 15, 15);
    /** Soul Bond: the wearer gets amount % of their own maximum aura back every second. Learnt by being put on so many times. */
    public ArmorSkill soulBond = new ArmorSkill().set(8, 0, 10, 0, 2, 0);
    /** Aegis: amount % of every hit on the wearer simply does not land. Learnt by time spent worn. */
    public ArmorSkill aegis = new ArmorSkill().set(12, 0, 0, 30, 15, 0);
    /**
     * When the armour cannot pay a second's magicules (for being worn and for its skills), its wearer pays
     * instead, this many times over. If the wearer cannot either, the skills switch off, and then the armour falls off.
     */
    public double armorWearerPaysTimes = 3.0;

    /** The skills by the name they are registered under. */
    public java.util.Map<String, ArmorSkill> armorSkills() {
        java.util.Map<String, ArmorSkill> skills = new java.util.LinkedHashMap<>();
        skills.put("reinforce", reinforce);
        skills.put("mend", mend);
        skills.put("overdrive", overdrive);
        skills.put("soul_bond", soulBond);
        skills.put("aegis", aegis);
        return skills;
    }

    /** The forms by the name their race is registered under. */
    public java.util.Map<String, ArmorForm> armorForms() {
        java.util.Map<String, ArmorForm> forms = new java.util.LinkedHashMap<>();
        forms.put("living_armor", livingArmor);
        forms.put("guardian_armor", guardianArmor);
        forms.put("fortress_armor", fortressArmor);
        forms.put("cursed_armor", cursedArmor);
        forms.put("berserker_armor", berserkerArmor);
        forms.put("sovereign_armor", sovereignArmor);
        return forms;
    }

    /** Writes the settings back to the file they came from (after the mod itself has changed one). */
    public static void save() {
        Config config = get();
        Path file = FabricLoader.getInstance().getConfigDir().resolve("tensura_skill_extras.json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(config), StandardCharsets.UTF_8);
        } catch (IOException e) {
            SkillExtras.LOG.warn("Could not write {}: {}", file, e.toString());
        }
    }

    public Config() {}

    private Config(int unused) {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Config current;

    public static Config get() {
        if (current == null) {
            current = load(FabricLoader.getInstance().getConfigDir().resolve("tensura_skill_extras.json"));
        }
        return current;
    }

    /** For tests: use these settings instead of the file's. */
    public static void set(Config config) {
        current = config;
    }

    public static Config load(Path file) {
        Config config = new Config();
        try {
            if (Files.exists(file)) {
                JsonObject json = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
                if (json != null && (!json.has("configVersion") || json.get("configVersion").getAsInt() < 2)) {
                    // Written by 1.0.0: its pace was found too fast, so the new one replaces it.
                    json.remove("pressureGrowSeconds");
                    json.remove("pressureStopSeconds");
                }
                if (json != null) {
                    json.addProperty("configVersion", VERSION);
                }
                Config read = GSON.fromJson(json, Config.class);
                if (read != null) {
                    config = read;
                }
            }
        } catch (IOException | RuntimeException e) {
            SkillExtras.LOG.warn("Could not read {}, using the built-in settings: {}", file, e.toString());
            return config.tidied();
        }
        config = config.tidied();
        try {
            // Written back every time, so a setting added by a newer version shows up in the file.
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(config), StandardCharsets.UTF_8);
        } catch (IOException e) {
            SkillExtras.LOG.warn("Could not write {}: {}", file, e.toString());
        }
        return config;
    }

    /** Keeps hand-edited numbers within what the skills can work with. */
    Config tidied() {
        configVersion = VERSION;
        auraRegenPercent = clamp(auraRegenPercent, 0, 100);
        magiculeRegenPercent = clamp(magiculeRegenPercent, 0, 100);
        masteredRegenMultiplier = clamp(masteredRegenMultiplier, 1, 100);
        pressureStartRadius = clamp(pressureStartRadius, 1, 64);
        pressureMaxRadius = clamp(pressureMaxRadius, pressureStartRadius, 64);
        pressureGrowSeconds = clamp(pressureGrowSeconds, 0.5, 600);
        pressureStopSeconds = clamp(pressureStopSeconds, 0.5, 600);
        pressureCostStart = clamp(pressureCostStart, 0, 1e9);
        pressureCostFull = clamp(pressureCostFull, 0, 1e9);
        pressureCooldownSeconds = clamp(pressureCooldownSeconds, 0, 3600);
        pressureCooldownSecondsMastered = clamp(pressureCooldownSecondsMastered, 0, 3600);
        armorRange = clamp(armorRange, 1, 64);
        armorRequestSeconds = clamp(armorRequestSeconds, 5, 600);
        armorBreakHealth = clamp(armorBreakHealth, 1, 1000);
        armorBreakCooldownSeconds = clamp(armorBreakCooldownSeconds, 0, 3600);
        Config fresh = new Config(0);
        if (livingArmor == null) livingArmor = fresh.livingArmor;
        if (guardianArmor == null) guardianArmor = fresh.guardianArmor;
        if (fortressArmor == null) fortressArmor = fresh.fortressArmor;
        if (cursedArmor == null) cursedArmor = fresh.cursedArmor;
        if (berserkerArmor == null) berserkerArmor = fresh.berserkerArmor;
        if (sovereignArmor == null) sovereignArmor = fresh.sovereignArmor;
        armorForms().values().forEach(ArmorForm::tidy);
        if (reinforce == null) reinforce = fresh.reinforce;
        if (mend == null) mend = fresh.mend;
        if (overdrive == null) overdrive = fresh.overdrive;
        if (soulBond == null) soulBond = fresh.soulBond;
        if (aegis == null) aegis = fresh.aegis;
        armorSkills().values().forEach(ArmorSkill::tidy);
        aegis.amount = clamp(aegis.amount, 0, 90);
        armorWearerPaysTimes = clamp(armorWearerPaysTimes, 1, 100);
        return this;
    }

    private static double clamp(double value, double low, double high) {
        return Double.isNaN(value) ? low : Math.max(low, Math.min(high, value));
    }

    /** How far the aura reaches after the key has been held this long. */
    public double radiusAfter(int heldTicks) {
        double grown = Math.min(1.0, heldTicks / (pressureGrowSeconds * 20.0));
        return pressureStartRadius + (pressureMaxRadius - pressureStartRadius) * grown;
    }

    /** How much of their speed those inside have lost by then: 0 is none, 1 is all of it. */
    public double slowAfter(int heldTicks) {
        return Math.min(1.0, heldTicks / (pressureStopSeconds * 20.0));
    }

    /** What a second of it costs by then, in aura. */
    public double costAfter(int heldTicks) {
        double grown = Math.min(1.0, heldTicks / (pressureGrowSeconds * 20.0));
        return pressureCostStart + (pressureCostFull - pressureCostStart) * grown;
    }
}
