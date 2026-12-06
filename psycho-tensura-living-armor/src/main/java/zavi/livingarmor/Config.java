package zavi.livingarmor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every number of the mod, kept in config/psycho_living_armor.json. A
 * setting a newer version adds is written into an existing file the next
 * time it is read, so it can be seen and changed.
 */
public class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static Config current;

    public int configVersion = 1;

    /** Whether the Living Armor has been put on Tensura's race selection lists (done once). */
    public boolean addedToRaceList = false;

    // ---- the stages ----

    /** One stage of the race. */
    public static class StageNumbers {
        /** The body Tensura gives the stage: aura and magicules when it is reached, and what is added to an ordinary player's 20 health. */
        public double minAura, maxAura, minMagicule, maxMagicule, health, spiritualHealth, attack, speed, knockbackResistance;
        /** Base EP (greatest aura plus greatest magicules) needed to become this stage. */
        public double evolveEP;
        /** How many constructs it may keep at once, and its command capacity. */
        public int constructs;
        public double capacity;
        /** How far its orders reach, in blocks. */
        public double commandRange;
        /** The percentage of every blow on its wearer that it takes on itself. */
        public double interceptPercent;
        /** What being worn costs: this percentage of its greatest magicules every second. */
        public double attachUpkeepPercent;
        /** The percentage of its worn armor's protection that its spirit adds on top. */
        public double attunePercent;
        /** Speed lost for every armor point worn, in percent (a heavy vessel is slow for a young spirit). */
        public double weightPercent;
        /** Without any armor: blows are this many times as hard, and this percentage of its greatest spiritual health seeps away every second. */
        public double exposedDamage, exposedDrainPercent;
        /** Magicule regeneration, as a multiplier added to Tensura's own (0.5 is half as much again). */
        public double magiculeRegeneration;
        /** The chance, in percent, that a blow costs its worn armor no durability. */
        public double durabilitySavedPercent;

        StageNumbers body(double minAura, double maxAura, double minMagicule, double maxMagicule, double health, double spiritual, double attack, double speed, double knockback) {
            this.minAura = minAura; this.maxAura = maxAura; this.minMagicule = minMagicule; this.maxMagicule = maxMagicule;
            this.health = health; this.spiritualHealth = spiritual; this.attack = attack; this.speed = speed; this.knockbackResistance = knockback;
            return this;
        }

        StageNumbers legion(double ep, int constructs, double capacity, double range) {
            this.evolveEP = ep; this.constructs = constructs; this.capacity = capacity; this.commandRange = range;
            return this;
        }

        StageNumbers worn(double intercept, double upkeep) {
            this.interceptPercent = intercept; this.attachUpkeepPercent = upkeep;
            return this;
        }

        StageNumbers vessel(double attune, double weight, double exposedDamage, double exposedDrain, double regeneration, double durabilitySaved) {
            this.attunePercent = attune; this.weightPercent = weight; this.exposedDamage = exposedDamage; this.exposedDrainPercent = exposedDrain;
            this.magiculeRegeneration = regeneration; this.durabilitySavedPercent = durabilitySaved;
            return this;
        }
    }

    public Map<String, StageNumbers> stages = defaultStages();

    private static Map<String, StageNumbers> defaultStages() {
        Map<String, StageNumbers> s = new LinkedHashMap<>();
        s.put("living_armor", new StageNumbers().body(400, 600, 900, 1200, 0, 20, 0, -0.01, 0.1)
                .legion(0, 1, 2, 16).worn(15, 0.5).vessel(10, 1.2, 2.0, 2.0, 0, 0));
        s.put("enchanted_armor", new StageNumbers().body(6000, 6000, 14000, 14000, 10, 40, 1, -0.005, 0.2)
                .legion(20000, 3, 6, 24).worn(20, 0.4).vessel(15, 0.8, 1.75, 1.0, 0.25, 15));
        s.put("dread_armor", new StageNumbers().body(40000, 40000, 100000, 100000, 30, 100, 3, 0, 0.3)
                .legion(140000, 6, 15, 32).worn(25, 0.33).vessel(20, 0.4, 1.5, 0, 0.4, 25));
        s.put("arcane_armor_lord", new StageNumbers().body(120000, 120000, 280000, 280000, 60, 240, 5, 0.005, 0.4)
                .legion(400000, 12, 32, 48).worn(30, 0.28).vessel(25, 0, 1.25, 0, 0.6, 35));
        s.put("sovereign_armor", new StageNumbers().body(250000, 250000, 550000, 550000, 100, 500, 8, 0.01, 0.5)
                .legion(800000, 24, 72, 64).worn(35, 0.25).vessel(30, 0, 1.1, 0, 0.8, 45));
        s.put("abyssal_armor_sovereign", new StageNumbers().body(1000000, 1000000, 1000000, 1000000, 160, 900, 16, 0.02, 0.5)
                .legion(0, 24, 84, 72).worn(35, 0.25).vessel(30, 0, 1.0, 0, 1.0, 50));
        s.put("celestial_armor_sovereign", new StageNumbers().body(1000000, 1000000, 1000000, 1000000, 200, 1100, 10, 0.01, 0.6)
                .legion(0, 24, 76, 72).worn(45, 0.2).vessel(35, 0, 1.0, 0, 1.0, 55));
        return s;
    }

    /** What the evolutions ask for besides EP. */
    public static class Evolving {
        /** Enchanted Armor: damage dealt with its own hands, damage taken for others who were under half health, and constructs raised plus foes they felled. */
        public double enchantedDamageDealt = 400, enchantedProtected = 40, enchantedCommanded = 5;
        /** Dread Armor: foes of at least a third of its own EP felled by it or its constructs, everything its constructs have felled, and enchanted armor pieces given up in the ritual. */
        public double dreadStrongKills = 5, dreadConstructKills = 60, dreadRitualPieces = 4;
        /** The rite only takes an armor piece whose enchantment levels add up to at least this. */
        public int ritualEnchantLevels = 1;
        /** A foe counts as strong from this share of the spirit's own EP. */
        public double strongFoeShare = 0.33;
        /** Arcane Armor Lord: felled by its constructs, and damage taken in a wearer's place. */
        public double lordConstructKills = 250, lordIntercepted = 1500;
        /** Sovereign Armor: Tensura's bosses beaten, and constructs raised to veteran standing. */
        public int sovereignBosses = 3;
        public double sovereignVeterans = 3;
    }

    public Evolving evolving = new Evolving();

    // ---- the legion: constructs raised from armor ----

    /** What the constructs' roles do, and what a veteran gains. */
    public static class RoleNumbers {
        /** Guardian: takes this percentage of a blow on its owner, whoever it guards, or a fellow construct within this many blocks. */
        public double guardianRange = 4, guardianTakesPercent = 30;
        /** A construct with a shield stops a blow from the front whole this often, in percent; a Guardian this often. */
        public double shieldBlockPercent = 25, guardianShieldBlockPercent = 60;
        /** Vanguard: every few seconds it draws onto itself whatever within this many blocks is after its owner or its fellows. */
        public double vanguardTauntRange = 8, vanguardTauntSeconds = 3;
        /** Duelist: slips this percentage of blows struck at it by hand, and chases this many times as far. */
        public double duelistEvadePercent = 25, duelistLeashTimes = 1.5;
        /** A construct with a bow or crossbow: shoots from up to this far, this often (seconds), and backs away from a foe nearer than this. A Marksman's own figures follow. */
        public double bowRange = 14, bowSeconds = 2.5, bowKeepFrom = 5, bowSpread = 8;
        public double marksmanRange = 22, marksmanSeconds = 1.4, marksmanSpread = 1.5, marksmanDamageTimes = 1.3;
        /** Spellbound: a spell every this many seconds, within this many blocks, each paid from its own reserve. The bolt's damage grows by a quarter for each stage of the owner. */
        public double spellSeconds = 3, spellRange = 14, boltDamage = 6, boltReserve = 15, wardReserve = 25, wardSeconds = 8, mendReserve = 30, mendPercent = 15;
        /** Sentinel: at its post it takes this many times a blow, and tells its owner of foes no more often than this many seconds. */
        public double sentinelPostDamage = 0.8, sentinelAlertSeconds = 30;
        /** A veteran, for each of its five ranks: sees this many blocks further, and gains this many points on each chance above. (It also thinks a little faster, lives a little longer and costs a little less to keep.) */
        public double rankSight = 1, rankChancePercent = 2;
    }

    public RoleNumbers roles = new RoleNumbers();

    /** Every number of being worn: a Living Armor on a willing player, or one of its constructs on one. */
    public static class Worn {
        /** How near the two must be for the asking, in blocks, and how long the asked has to answer, in seconds. */
        public double range = 6, offerSeconds = 30;
        /** A Living Armor falls off its wearer when its health is under this percentage of its greatest (it is never killed by what it takes for them), and cannot be worn again for this many seconds. */
        public double breakBelowPercent = 15, brokenRestSeconds = 30;
        /** Every point of damage it takes for its wearer costs this percentage of its greatest magicules, and this many points of its own health. */
        public double interceptCostPercent = 0.02, interceptedHurtsTimes = 1.0;
        /** What is left of a blow is then lessened: by this percentage for each point of the armor's own protection (armor plus twice toughness), by this for each enchantment level on it (from the Enchanted Armor on), and never by more than the cap. This is instead of adding armor points to the wearer. */
        public double protectPercentPerPoint = 0.5, protectPercentPerEnchantLevel = 0.3, protectCapPercent = 30;
        /** Barrier: stops damage up to this percentage of the armor's greatest health, for this long, at this percentage of its greatest magicules, and then cannot be raised for this many seconds. */
        public double barrierPercentOfHealth = 60, barrierSeconds = 8, barrierCostPercent = 6, barrierCooldown = 30;
        /** Magicule Transfer: this percentage of the armor's greatest magicules to the wearer at a time. */
        public double transferPercent = 5, transferCooldown = 2;
        /** Emergency Guard: for this long the armor takes this percentage of every blow. */
        public double guardInterceptPercent = 80, guardSeconds = 4, guardCostPercent = 8, guardCooldown = 45;
        /** Threat Warning: foes within this many blocks of the wearer are shown to them. */
        public double warnRange = 16, warnCostPercent = 1, warnCooldown = 10;
        /** A worn construct: takes this percentage of every blow; spends this percentage of its full reserve each second and this many magicules of it for each point of damage taken; and must be within this many blocks of whoever is to wear it. */
        public double constructInterceptPercent = 15, constructReservePercent = 0.25, constructReservePerDamage = 2, constructReach = 12;
        /** A worn construct leaves its wearer of its own accord under this percentage of its health when its stance is defensive, and under this when passive. An aggressive one stays to the end, and is destroyed with all it wore. */
        public double defensiveLeavesBelowPercent = 25, passiveLeavesBelowPercent = 50;
        /** Tensura skills a worn armor may use from inside its wearer: every skill of these kinds (resistance, intrinsic, common, extra, unique, ultimate), plus those named by id, minus those named in the last list. The mod's own skills can always be used. Unique and Ultimate Skills are left out unless the host adds them. */
        public java.util.List<String> skillTypesWhileWorn = new java.util.ArrayList<>(java.util.List.of("intrinsic", "common", "extra"));
        public java.util.List<String> skillsWhileWorn = new java.util.ArrayList<>();
        public java.util.List<String> skillsNeverWhileWorn = new java.util.ArrayList<>();
    }

    public Worn worn = new Worn();


    /** Every number of the animated armor. A construct's "strength" is read from its equipment: armor points, twice its toughness, ten times its knockback resistance, one and a half times its weapon's damage, and something for each enchantment level, a shield and Tensura gear EP. */
    public static class Legion {
        /** What an enchantment level, a shield, and each tenfold of Tensura gear EP add to a construct's strength. */
        public double strengthPerEnchantLevel = 0.75, strengthForShield = 3, strengthPerGearEPTenfold = 4;
        /** Health: this much, plus this much for each point of strength; then scaled by how whole the armor is (from wornShare of it when nearly broken, to all of it when new) and by the owner's stage. */
        public double healthBase = 10, healthPerStrength = 1.2, wornShare = 0.6;
        /** Each stage of the owner past the first adds this share to a construct's health, and this many points to its bare-handed blow. */
        public double healthPerStage = 0.12, damagePerStage = 0.5;
        /** A construct's bare-handed blow, and its walking speed before the weight of its armor (each armor point slows it by weightPerArmorPoint, at most heaviestWeight). */
        public double bareDamage = 2, speed = 0.30, weightPerArmorPoint = 0.002, heaviestWeight = 0.06;
        /** Estimated EP: this much for each point of strength, more by this share for each stage of the owner, plus this share of the gear's own Tensura EP. */
        public double epPerStrength = 45, epPerStage = 0.25, gearEPShare = 0.5;
        /** Command capacity: a construct costs one point for each this-much strength (to the nearest half), never under the least. */
        public double strengthPerCapacityPoint = 20, leastCapacity = 0.5;
        /** Magicules, the plain part: to raise one, for each point of strength; to keep one, a second, for each point of capacity it costs; and the reserve it is given to spend itself (a base and for each point of strength). */
        public double createPerStrength = 2, upkeepPerCapacityPoint = 0.5, reserveBase = 200, reservePerStrength = 20;
        /** Magicules, the part that is a share of the owner's own greatest: these percentages are what a legion filling the owner's whole command would cost, to raise and to keep each second; a construct pays by the part of the command it takes. Tensura gives back only a few magicules a second, so with the spirit's own recovery (magiculeBackPercent) about half a command can be kept for ever and a full one for about half an hour. */
        public double createPercentOfMax = 40, upkeepPercentOfMax = 0.10;
        /** How far a construct sees foes, how far it follows behind, and how far from its post it will chase one. */
        public double sight = 20, followFrom = 6, followTo = 3, leash = 24;
        /** A following construct further than this from its owner is brought to their side (as a tamed wolf is). */
        public double bringCloserBeyond = 40;
        /** Constructs fade from the world this long after their owner leaves the game, and are back when the owner is. */
        public double ownerAwaySeconds = 60;
        /** May a construct ever be set on a player? Only on its owner's word, and only where the server allows fighting between players. */
        public boolean mayAttackPlayers = true;
        /** A construct whose reserve is empty strikes this much weaker. */
        public double emptyReserveDamage = 0.6;
        /** An owner who cannot pay the upkeep: each construct pays this many times its upkeep from its own reserve instead, and one with an empty reserve falls dormant after this many seconds. */
        public double starvedReserveTimes = 4, starvedDormantSeconds = 30;
        /** Dormancy: no sooner than this long after a construct last fought, this long to wake one, and what waking costs as a share of what raising it did. */
        public double dormantCombatLockSeconds = 15, wakeSeconds = 5, wakeCostShare = 0.25;
        /** Emergency Recall costs, for each point of the construct's capacity: this much, plus this much a block; from another world it is priced as this many blocks. */
        public double recallBase = 2, recallPerBlock = 0.1, recallOtherWorldBlocks = 400;
        /** And the share of the owner's greatest magicules a recall costs, for a legion filling the whole command: this percentage, plus this much a block. */
        public double recallPercentOfMax = 5, recallPercentPerBlock = 0.05;
        /** How many dormant constructs may be kept, as a multiple of the stage's active limit. */
        public double dormantPerActive = 2;
    }

    public Legion legion = new Legion();

    /** The workshop: repairing, re-equipping and mending a construct. */
    public static class Forge {
        /** How near its owner an active construct must be to be worked on (a dormant one is always at hand), and how long after it last fought. */
        public double reach = 8, afterFightSeconds = 10;
        /** One piece of an item's own repair material (iron for iron, as on an anvil) restores this share of its durability; an item with no such material is repaired by giving up another of the same item, which restores what that one had left and this much more. */
        public double repairPercentPerMaterial = 25, sameItemBonusPercent = 12;
        /** And the magicules a repair takes: this many for each point of durability restored, more by this share for each enchantment level on the piece. */
        public double repairMagiculePerPoint = 0.5, repairMorePerEnchantLevel = 0.1;
        /** Giving a construct a new piece (the old one is destroyed) costs this share of what raising it with the new set would, or the whole difference if the new set is dearer than all that was paid before. */
        public double replaceCostShare = 0.25;
        /** Mending a construct's body costs this many magicules for each point of health, more with its owner's stage as its health is. */
        public double mendMagiculePerHealth = 3;
    }

    public Forge forge = new Forge();

    /** The Unique Skill Armorer. */
    public static class Armorer {
        /** It is learnt by a Living Armor of at least this stage (0 the first, 1 Enchanted Armor...) that has repaired or re-equipped this often and has this many commands to its name (constructs raised, and foes they felled). */
        public int needStageTier = 1;
        public double needForged = 8, needCommanded = 25;
        /** Mastered, its standing gifts and the length of an imbuement are this many times greater. */
        public double masteredTimes = 1.5;
        /** How far its arts reach, and how long before Imbuement or Repair can be used again. */
        public double reach = 12, cooldownSeconds = 5;
        /** Spiritual Imbuement: costs this share of the owner's greatest magicules on top of what fills the construct's reserve; for this long, blows on the construct land this much lighter. */
        public double imbuePercent = 3, imbueSeconds = 60, imbueDamageTimes = 0.8;
        /** Spiritual Repair: a piece of repair material goes this many times as far as in the workshop. */
        public double repairGoesFurther = 2;
        /** Parallel Command: this many more constructs, and this share more command capacity. */
        public double parallelConstructs = 1, parallelCapacityPercent = 10;
        /** Armor Manipulation: this share more command range, and a young spirit's armor weighs on it this much (1: as ever). */
        public double manipulationRangePercent = 25, manipulationWeightTimes = 0.5;
        /** Shared Armament: a wearer gets this many times as much from the armor's enchantments. */
        public double armamentTimes = 1.5;
        /** Tactical Network: a construct with no foe of its own takes up one that a fellow within this many blocks is fighting. */
        public double networkRange = 32;
    }

    public Armorer armorer = new Armorer();

    /** What the two awakened stages add, each in its own way. */
    public static class Paths {
        /** Abyssal Armor Sovereign: its constructs' blows are this many times as hard, and this percentage of each blow is dealt again as harm to the soul. */
        public double abyssalStrikeTimes = 1.15, abyssalSoulPercent = 10;
        /** Celestial Armor Sovereign: blows on its constructs are this many times as hard; worn, it takes one harmful effect off its wearer every so many seconds, for this percentage of its greatest magicules. */
        public double celestialWardTimes = 0.85, purifySeconds = 10, purifyCostPercent = 1;
    }

    public Paths paths = new Paths();

    /** The two Ultimate Skills. An awakened Living Armor that has mastered Armorer chooses one, once. */
    public static class Ultimate {
        /** Hephaestus, Spiritual Foundry: raising, repairs, new pieces, mending and field repair cost this many times as much. */
        public double foundryTimes = 0.7;
        /** Hephaestus, Divine Armament: a construct that takes this much command or more is kept for this many times the upkeep. */
        public double armamentFromCapacity = 3, armamentUpkeepTimes = 0.7;
        /** Hephaestus, Legion Authority: this percentage more command, and orders heard this percentage further. */
        public double authorityCapacityPercent = 20, authorityRangePercent = 25;
        /** Hephaestus, Sovereign Arsenal: this many more constructs may be kept asleep, and waking one costs and takes this many times as much. */
        public int arsenalVessels = 4;
        public double arsenalWakeTimes = 0.2;
        /** Hephaestus, Shared Perception: for this percentage of magicules, what the constructs fight and what stands near them is told and outlined for this long. */
        public double perceptionCostPercent = 2, perceptionSeconds = 10, perceptionNear = 12, perceptionCooldown = 20;
        /** Aegis, Absolute Guard: for this long, this percentage of every blow on the one guarded is stopped; it costs this percentage of magicules to raise and this percentage for each point stopped, and ends when that cannot be paid. */
        public double guardSeconds = 6, guardStopsPercent = 80, guardCostPercent = 12, guardCostPercentPerDamage = 0.15, guardCooldown = 90;
        /** Aegis, Spiritual Sanctuary: a field this wide, for this long; blows on friends inside are this percentage lighter and they mend this much a second. */
        public double sanctuaryRadius = 8, sanctuarySeconds = 15, sanctuaryCostPercent = 8, sanctuaryCostPercentPerSecond = 0.5, sanctuaryEasesPercent = 30, sanctuaryHealPerSecond = 1,
                sanctuaryCooldown = 120;
        /** Aegis, Life Link: a worn armor takes this many points more of each blow, for this many times the magicules. */
        public double lifeLinkInterceptPoints = 10, lifeLinkCostTimes = 0.75;
        /** Aegis, Energy Circulation: magicules given to a wearer arrive this many times over. */
        public double circulationTimes = 1.5;
        /** Aegis, Guardian Intervention: a blow that would kill the wearer is taken whole, for this percentage of the armor's health and of its greatest magicules; then not again for this long. */
        public double interventionHealthPercent = 50, interventionCostPercent = 25, interventionCooldown = 300;
        /** Aegis, Multi-Guardian Network: constructs worn by others take this many points more of each blow. */
        public double guardiansInterceptPoints = 15;
    }

    public Ultimate ultimate = new Ultimate();

    /** Sovereign's Domain. */
    public static class Domain {
        /** How wide (blocks from its middle), how long at most, what raising it costs (percentage of greatest magicules), what it costs each second, and how long before another. */
        public double radius = 24, seconds = 60, costPercent = 10, costPercentPerSecond = 0.6, cooldown = 180;
        /** Inside: constructs move this percentage faster, Guardians and Sentinels take this percentage less, and every construct's reserve fills by this percentage a second. */
        public double speedPercent = 20, defendersEasePercent = 20, reservePercentPerSecond = 2;
        /** It breaks when its owner loses this percentage of their greatest spiritual health within a second. */
        public double breaksOnSoulLossPercent = 10;
        /** The Abyssal domain slows foes inside (the level of Slowness, 0 for none); the Celestial one mends friends inside by this much a second. */
        public int abyssalSlowness = 1;
        public double celestialHealPerSecond = 0.5;
    }

    public Domain domain = new Domain();

    /** The Legion Commander: it leads this many of its owner's nearest constructs within this reach, and they keep step this percentage faster. */
    public static class Commander {
        public double reach = 12, speedPercent = 10;
        public int leads = 6;
    }

    public Commander commander = new Commander();

    // ---- the Armor Vessel ----

    /** A Living Armor whose vessel is not bare gets this percentage of its greatest magicules back each second, on top of what Tensura gives everyone (which is a few a second however great one is). Not while it is worn by someone. */
    public double magiculeBackPercent = 0.05;

    /** Item ids of the armor a new Living Armor is given to live in (head, chest, legs, feet). Empty for none. */
    public List<String> starterArmor = List.of("minecraft:chainmail_helmet", "minecraft:chainmail_chestplate", "minecraft:chainmail_leggings", "minecraft:chainmail_boots");
    /** A first-stage spirit that comes back from death with no armor at all is given the starter armor again, at most once in this many minutes (0: never). */
    public double starterArmorAgainMinutes = 20;
    /** For every piece of the four that is missing: blows are this much harder, in percent. */
    public double missingPieceDamagePercent = 10;
    /** A worn piece under this percentage of its durability counts as half a piece for the spirit's own bonus. */
    public double wornOutBelowPercent = 25;
    /** After respawning, a spirit without armor is spared the seeping for this many seconds. */
    public double exposedGraceSeconds = 120;

    // ---- reading and writing ----

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("psycho_living_armor.json");
    }

    public static synchronized Config get() {
        if (remote != null) {
            return remote;
        }
        if (current == null) {
            current = read();
        }
        return current;
    }

    /** In a player's game joined to someone else's server: that server's numbers, so that what the screens estimate is what the server will do. Null to forget them. */
    private static Config remote;

    public static synchronized void fromServer(String json) {
        if (json == null) {
            remote = null;
            return;
        }
        try {
            Config read = GSON.fromJson(json, Config.class);
            if (read != null) {
                read.tidy();
                remote = read;
            }
        } catch (RuntimeException e) {
            remote = null;
        }
    }

    /** This server's numbers, to send to the players' games. */
    public static synchronized String forPlayers() {
        return GSON.toJson(get());
    }

    /** For tests: a fresh set of defaults that is not written anywhere. */
    public static synchronized Config defaults() {
        return new Config();
    }

    private static Config read() {
        Path file = file();
        Config config = new Config();
        if (Files.exists(file)) {
            try {
                Config read = GSON.fromJson(Files.readString(file), Config.class);
                if (read != null) {
                    config = read;
                }
            } catch (Exception e) {
                LivingArmor.LOG.error("Could not read {}; using the defaults and leaving the file alone.", file, e);
                config.tidy();
                return config;
            }
        }
        config.tidy();
        write(config);
        return config;
    }

    /** Fills in what a file lacks and keeps numbers within sense. */
    void tidy() {
        Map<String, StageNumbers> all = defaultStages();
        if (stages == null) {
            stages = all;
        }
        for (Map.Entry<String, StageNumbers> e : all.entrySet()) {
            stages.putIfAbsent(e.getKey(), e.getValue());
        }
        for (StageNumbers n : stages.values()) {
            n.constructs = (int) clamp(n.constructs, 0, 64);
            n.capacity = clamp(n.capacity, 0, 1000);
            n.interceptPercent = clamp(n.interceptPercent, 0, 90);
            n.attachUpkeepPercent = clamp(n.attachUpkeepPercent, 0, 100);
            n.exposedDamage = clamp(n.exposedDamage, 1, 10);
            n.exposedDrainPercent = clamp(n.exposedDrainPercent, 0, 100);
            n.commandRange = clamp(n.commandRange, 4, 256);
            n.durabilitySavedPercent = clamp(n.durabilitySavedPercent, 0, 95);
        }
        if (worn == null) {
            worn = new Worn();
        }
        if (roles == null) {
            roles = new RoleNumbers();
        }
        if (legion == null) {
            legion = new Legion();
        }
        if (evolving == null) {
            evolving = new Evolving();
        }
        if (starterArmor == null) {
            starterArmor = List.of();
        }
        missingPieceDamagePercent = clamp(missingPieceDamagePercent, 0, 100);
        Tidy.rest(this);
    }

    static double clamp(double value, double low, double high) {
        return Double.isNaN(value) ? low : Math.max(low, Math.min(high, value));
    }

    public static synchronized void save() {
        if (current != null) {
            write(current);
        }
    }

    private static void write(Config config) {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(config));
        } catch (IOException e) {
            LivingArmor.LOG.error("Could not write {}", file(), e);
        }
    }
}
