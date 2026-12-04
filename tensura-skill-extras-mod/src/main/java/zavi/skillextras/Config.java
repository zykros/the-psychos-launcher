package zavi.skillextras;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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
     * Living Armor race; nothing older needed changing for it. 4 (mod 1.4.0) made everything the Living
     * Armor gives and costs a percentage: a file from before that has its forms and skills, which were
     * plain numbers under other names, replaced by the new ones.
     */
    public int configVersion = VERSION;
    static final int VERSION = 4;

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

    // Living Armor (the race): being worn by another player
    /** How near the Living Armor must be to the player it asks to wear it, in blocks. */
    public double armorRange = 5.0;
    /** How long that player has to answer. */
    public double armorRequestSeconds = 30.0;
    /** The armour breaks (is thrown off) when the damage it takes for its wearer leaves it at this much health or less. 4 is two hearts. */
    public double armorBreakHealth = 4.0;
    /** How long a broken armour must wait before it can be worn again. */
    public double armorBreakCooldownSeconds = 60.0;
    /** A worn armour takes its share of each hit this many times over: 1.5 is "50% harder". */
    public double armorHitMultiplier = 1.5;
    /**
     * When the armour cannot pay a second's magicules (for being worn and for its skills), its wearer pays
     * instead, this many times over. If the wearer cannot either, the skills switch off, and then the armour falls off.
     */
    public double armorWearerPaysTimes = 3.0;
    /** An armour that is not being worn gets this percentage of its maximum magicules back every second (worn, it gets none). */
    public double armorRestPercent = 0.5;
    /**
     * Possession (the daemons' skill and the magic). The mob's EP is measured against the player's: a mob under
     * possessionInstantBelow times the player's is possessed at once; one up to possessionBattleUpTo times is fought
     * for in a battle of wills, in turns; anything stronger, and any boss, cannot be possessed.
     * possessionBattleUpTo 0 switches all of this off and leaves Tensura's own rule (a quarter, or nearly dead).
     */
    public double possessionInstantBelow = 0.5;
    public double possessionBattleUpTo = 2.0;
    /** How long the player has to choose a move; after that, Guard is chosen. */
    public double possessionTurnSeconds = 10;
    /** Losing a battle costs this percentage of the player's greatest magicules and spiritual health (never the last of either). */
    public double possessionLossPercent = 20;
    /** And Possession cannot be used again for this many seconds. */
    public int possessionCooldownSeconds = 60;
    /** Two of the armour's skills make a combo when the second is used within this many seconds of the first. */
    public double armorComboSeconds = 5.0;
    /** Set once the race has been added to Tensura's race selection lists, so that removing it there by hand sticks. */
    public boolean armorAddedToRaceList = false;

    /**
     * One form of the Living Armor. Everything its wearer gets is a share of the armour's own body, so a
     * stronger armour gives more. The first block is those shares, the second what wearing does to the
     * wearer's own numbers (a minus is a downside), the third what it costs, the fourth the form's own
     * body and what it takes to evolve into it.
     */
    public static class ArmorForm {
        /** The wearer gets this percentage of the armour's own armour, toughness, maximum health, attack and knockback resistance. */
        public double armorPercent, toughnessPercent, healthPercent, attackPercent, knockbackPercent;

        /** Percentages of the wearer's own maximum health, attack speed, walking speed and jump. */
        public double wearerHealthPercent, wearerAttackSpeedPercent, wearerSpeedPercent, wearerJumpPercent;
        /** The wearer is healed by this percentage of the damage they deal. */
        public double wearerLifestealPercent;
        /** A blow that would kill the wearer breaks the armour instead and leaves the wearer alive. */
        public boolean savesWearersLife;

        /** The armour takes this percentage of every hit on its wearer (and takes it armorHitMultiplier times over). */
        public double damageSharePercent;
        /** The armour pays this percentage of its maximum magicules each second while worn. */
        public double magiculeDrainPercent;
        /** The wearer loses this percentage of their maximum aura each second while wearing it. */
        public double wearerAuraDrainPercent;

        public double minAura, maxAura, minMagicule, maxMagicule;
        /** The form's body: added to an ordinary player's 20 health, 0 armour, 1 attack and 0.1 speed. */
        public double ownHealth, ownArmor, ownToughness, ownAttack, ownSpeed, ownKnockbackResistance;
        /** To evolve into this form: this much EP, and this many minutes spent worn in all. */
        public double evolveEP, evolveWornMinutes;

        ArmorForm gives(double armor, double toughness, double health, double attack, double knockback) {
            armorPercent = armor; toughnessPercent = toughness; healthPercent = health; attackPercent = attack; knockbackPercent = knockback;
            return this;
        }

        ArmorForm wearer(double health, double attackSpeed, double speed, double jump, double lifesteal, boolean saves) {
            wearerHealthPercent = health; wearerAttackSpeedPercent = attackSpeed; wearerSpeedPercent = speed; wearerJumpPercent = jump;
            wearerLifestealPercent = lifesteal; savesWearersLife = saves;
            return this;
        }

        ArmorForm cost(double share, double drain, double auraDrain) {
            damageSharePercent = share; magiculeDrainPercent = drain; wearerAuraDrainPercent = auraDrain;
            return this;
        }

        ArmorForm body(double aura, double magicule, double health, double armor, double toughness, double attack, double speed, double knockback, double ep, double minutes) {
            minAura = aura; maxAura = aura * 1.5; minMagicule = magicule; maxMagicule = magicule * 1.5;
            ownHealth = health; ownArmor = armor; ownToughness = toughness; ownAttack = attack; ownSpeed = speed; ownKnockbackResistance = knockback;
            evolveEP = ep; evolveWornMinutes = minutes;
            return this;
        }

        void tidy() {
            armorPercent = clamp(armorPercent, 0, 1000);
            toughnessPercent = clamp(toughnessPercent, 0, 1000);
            healthPercent = clamp(healthPercent, 0, 1000);
            attackPercent = clamp(attackPercent, 0, 1000);
            knockbackPercent = clamp(knockbackPercent, 0, 1000);
            wearerHealthPercent = clamp(wearerHealthPercent, -90, 500);
            wearerSpeedPercent = clamp(wearerSpeedPercent, -90, 500);
            wearerJumpPercent = clamp(wearerJumpPercent, -90, 500);
            wearerAttackSpeedPercent = clamp(wearerAttackSpeedPercent, -90, 500);
            wearerLifestealPercent = clamp(wearerLifestealPercent, 0, 100);
            damageSharePercent = clamp(damageSharePercent, 0, 100);
            magiculeDrainPercent = clamp(magiculeDrainPercent, 0, 100);
            wearerAuraDrainPercent = clamp(wearerAuraDrainPercent, 0, 100);
            minAura = clamp(minAura, 1, 1e9);
            maxAura = clamp(maxAura, minAura, 1e9);
            minMagicule = clamp(minMagicule, 1, 1e9);
            maxMagicule = clamp(maxMagicule, minMagicule, 1e9);
            ownHealth = clamp(ownHealth, -18, 10000);
            ownArmor = clamp(ownArmor, 0, 1000);
            ownToughness = clamp(ownToughness, 0, 1000);
            evolveEP = clamp(evolveEP, 0, 1e12);
            evolveWornMinutes = clamp(evolveWornMinutes, 0, 1e6);
        }
    }

    //                                gives: armour tough health attack knock | wearer: health atk% spd% jump% steal saves
    public ArmorForm livingArmor = new ArmorForm().gives(50, 50, 15, 0, 0).wearer(0, 0, -5, 0, 0, false)
            .cost(20, 0.3, 0).body(200, 1500, 10, 12, 0, 0, -0.01, 0.3, 0, 0);
    public ArmorForm guardianArmor = new ArmorForm().gives(50, 50, 20, 0, 40).wearer(0, 0, -10, 0, 0, false)
            .cost(35, 0.3, 0).body(1500, 8000, 20, 20, 8, 1, -0.015, 0.5, 10000, 20);
    public ArmorForm fortressArmor = new ArmorForm().gives(60, 65, 20, 0, 75).wearer(0, 0, -20, -20, 0, true)
            .cost(50, 0.4, 0).body(15000, 80000, 60, 26, 12, 2, -0.02, 0.8, 100000, 60);
    public ArmorForm cursedArmor = new ArmorForm().gives(40, 0, 0, 50, 0).wearer(-20, 10, 0, 0, 0, false)
            .cost(10, 0.3, 0).body(1500, 8000, 10, 10, 0, 5, 0, 0.3, 10000, 20);
    public ArmorForm berserkerArmor = new ArmorForm().gives(35, 0, 0, 70, 0).wearer(-40, 20, 10, 0, 10, false)
            .cost(10, 0.4, 0.5).body(15000, 80000, 30, 12, 2, 9, 0.01, 0.3, 100000, 60);
    public ArmorForm sovereignArmor = new ArmorForm().gives(55, 65, 12, 40, 75).wearer(0, 10, -10, 0, 0, true)
            .cost(30, 0.5, 0).body(150000, 400000, 120, 30, 12, 7, 0, 0.8, 1000000, 180);

    /**
     * One of the Living Armor's support skills: a switch that, while it is on and the armour is worn,
     * does its good to the wearer and costs magicules every second.
     */
    public static class ArmorSkill {
        /** Percentage of the armour's maximum magicules each second while it is on and the armour is worn. */
        public double magiculeCostPercent;
        /** How it is learnt: on reaching this much EP, having been put on this many times, or having been worn this many minutes in all. (0 is "not needed".) */
        public double needEP;
        public int needTimesWorn;
        public double needWornMinutes;
        /** How much it does; what the number means is in the README, skill by skill. */
        public double amount, amount2;

        ArmorSkill set(double cost, double ep, int times, double minutes, double amount, double amount2) {
            magiculeCostPercent = cost; needEP = ep; needTimesWorn = times; needWornMinutes = minutes; this.amount = amount; this.amount2 = amount2;
            return this;
        }

        void tidy() {
            magiculeCostPercent = clamp(magiculeCostPercent, 0, 100);
            needEP = clamp(needEP, 0, 1e12);
            needTimesWorn = (int) clamp(needTimesWorn, 0, 1e6);
            needWornMinutes = clamp(needWornMinutes, 0, 1e6);
            amount = clamp(amount, 0, 1e6);
            amount2 = clamp(amount2, 0, 1e6);
        }
    }

    /** Reinforce: the wearer gets amount % more of the armour's own armour, and amount2 % more of its toughness. Learnt by EP. */
    public ArmorSkill reinforce = new ArmorSkill().set(0.1, 2000, 0, 0, 30, 30);
    /** Mend: each second the wearer gets back health worth amount % of the armour's own maximum health. Learnt by EP. */
    public ArmorSkill mend = new ArmorSkill().set(0.2, 10000, 0, 0, 3, 0);
    /** Overdrive: the wearer is amount % faster on foot and amount2 % faster with a weapon. Learnt by EP. */
    public ArmorSkill overdrive = new ArmorSkill().set(0.3, 50000, 0, 0, 15, 15);
    /** Soul Bond: the wearer gets amount % of their own maximum aura back every second. Learnt by being put on so many times. */
    public ArmorSkill soulBond = new ArmorSkill().set(0.15, 0, 10, 0, 2, 0);
    /** Aegis: amount % of every hit on the wearer simply does not land. Learnt by time spent worn. */
    public ArmorSkill aegis = new ArmorSkill().set(0.25, 0, 0, 30, 15, 0);

    /** The support skills by the name they are registered under. */
    public java.util.Map<String, ArmorSkill> armorSkills() {
        java.util.Map<String, ArmorSkill> skills = new java.util.LinkedHashMap<>();
        skills.put("reinforce", reinforce);
        skills.put("mend", mend);
        skills.put("overdrive", overdrive);
        skills.put("soul_bond", soulBond);
        skills.put("aegis", aegis);
        return skills;
    }

    /**
     * One of the Living Armor's arts: a skill it uses, with a key, from inside its wearer. It costs a
     * share of the armour's maximum magicules each use (each second, for one that is held).
     */
    public static class ArmorArt {
        public double magiculeCostPercent;
        /** How long before it can be used again. */
        public int cooldownSeconds;
        /** How it is learnt: by EP, by times put on, by minutes worn, or by this much damage taken for wearers. (0 is "not needed".) */
        public double needEP;
        public int needTimesWorn;
        public double needWornMinutes, needDamageTaken;
        /** How much it does and for how long; what the numbers mean is in the README, art by art. */
        public double amount, amount2, seconds;

        ArmorArt cost(double cost, int cooldown) {
            magiculeCostPercent = cost; cooldownSeconds = cooldown;
            return this;
        }

        ArmorArt learnt(double ep, int times, double minutes, double damage) {
            needEP = ep; needTimesWorn = times; needWornMinutes = minutes; needDamageTaken = damage;
            return this;
        }

        ArmorArt does(double amount, double amount2, double seconds) {
            this.amount = amount; this.amount2 = amount2; this.seconds = seconds;
            return this;
        }

        void tidy() {
            magiculeCostPercent = clamp(magiculeCostPercent, 0, 100);
            cooldownSeconds = (int) clamp(cooldownSeconds, 0, 36000);
            needEP = clamp(needEP, 0, 1e12);
            needTimesWorn = (int) clamp(needTimesWorn, 0, 1e6);
            needWornMinutes = clamp(needWornMinutes, 0, 1e6);
            needDamageTaken = clamp(needDamageTaken, 0, 1e9);
            amount = clamp(amount, 0, 1e6);
            amount2 = clamp(amount2, 0, 1e6);
            seconds = clamp(seconds, 0, 3600);
        }
    }

    /** Blood Transfusion (held): each second the armour gives up amount % of its own maximum health and the wearer is healed by amount2 % of that. */
    public ArmorArt transfusion = new ArmorArt().cost(0.1, 5).learnt(0, 1, 0, 0).does(5, 100, 0);
    /** Empower: the wearer's next blow within "seconds" does extra damage worth amount % of the armour's own attack. */
    public ArmorArt empower = new ArmorArt().cost(2, 12).learnt(5000, 0, 0, 0).does(300, 0, 6);
    /** Bulwark: for "seconds" the armour takes every hit for its wearer. */
    public ArmorArt bulwark = new ArmorArt().cost(4, 30).learnt(0, 0, 15, 0).does(0, 0, 5);
    /** Aura Burst: everything within amount blocks of the wearer is thrown back, hurt by amount2 % of the armour's attack, and slowed for "seconds". */
    public ArmorArt auraBurst = new ArmorArt().cost(4, 20).learnt(20000, 0, 0, 0).does(6, 150, 3);
    /** Retribution: for "seconds", whoever strikes the wearer takes amount % of the blow back. */
    public ArmorArt retribution = new ArmorArt().cost(3, 25).learnt(0, 0, 0, 500).does(30, 0, 6);
    /** Purge: the wearer's harmful effects are taken off, and for "seconds" they are amount % faster. */
    public ArmorArt purge = new ArmorArt().cost(3, 30).learnt(0, 25, 0, 0).does(30, 0, 4);

    /** The arts by the name they are registered under. */
    public java.util.Map<String, ArmorArt> armorArts() {
        java.util.Map<String, ArmorArt> arts = new java.util.LinkedHashMap<>();
        arts.put("transfusion", transfusion);
        arts.put("empower", empower);
        arts.put("bulwark", bulwark);
        arts.put("aura_burst", auraBurst);
        arts.put("retribution", retribution);
        arts.put("purge", purge);
        return arts;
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
                if (json != null && (!json.has("configVersion") || json.get("configVersion").getAsInt() < 4)) {
                    for (String key : List.of("livingArmor", "guardianArmor", "fortressArmor", "cursedArmor", "berserkerArmor", "sovereignArmor",
                            "reinforce", "mend", "overdrive", "soulBond", "aegis")) {
                        json.remove(key);
                    }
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
        armorHitMultiplier = clamp(armorHitMultiplier, 0, 100);
        armorRestPercent = clamp(armorRestPercent, 0, 100);
        armorComboSeconds = clamp(armorComboSeconds, 0, 600);
        possessionBattleUpTo = clamp(possessionBattleUpTo, 0, 100);
        possessionInstantBelow = clamp(possessionInstantBelow, 0, 100);
        possessionTurnSeconds = clamp(possessionTurnSeconds, 2, 600);
        possessionLossPercent = clamp(possessionLossPercent, 0, 100);
        possessionCooldownSeconds = (int) clamp(possessionCooldownSeconds, 0, 86400);
        if (transfusion == null) transfusion = fresh.transfusion;
        if (empower == null) empower = fresh.empower;
        if (bulwark == null) bulwark = fresh.bulwark;
        if (auraBurst == null) auraBurst = fresh.auraBurst;
        if (retribution == null) retribution = fresh.retribution;
        if (purge == null) purge = fresh.purge;
        armorArts().values().forEach(ArmorArt::tidy);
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
