package zavi.livingworld;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;

/**
 * Everything this mod asks of Tensura: Reincarnated, in one place. Tensura
 * is asked by name rather than built against, so the mod runs without it.
 * Names read from tensura-fabric 2.0.1.3 and manascore 4.0.0.2 (what the
 * pack has):
 * io.github.manasmods.tensura.storage.TensuraStorages.getExistenceFrom(LivingEntity).getEP(),
 * io.github.manasmods.manascore.race.api.RaceAPI.getRaceFrom(LivingEntity).getRace()
 * (an Optional of ManasRaceInstance, which has getRaceId()). Since 1.3.0
 * also its energy and skills: the existence's getMagicule / setMagicule /
 * getAura / setAura / markDirty, io.github.manasmods.tensura.util.EnergyHelper
 * (getMaxMagicule, getMaxAura, setMaxMagicule, setMaxAura),
 * io.github.manasmods.tensura.storage.AreaMagiculeHelper.consumeMagicule(LivingEntity, double)
 * (the magicules of the land where somebody stands), and
 * io.github.manasmods.manascore.skill.api.SkillAPI.getSkillsFrom(LivingEntity)
 * with learnSkill(Identifier) and getSkill(Identifier). Its creatures,
 * coins and goods are looked up by id in the game's own registries. If a
 * name is ever wrong, the answer is "unknown" and one warning is logged.
 */
public final class Tensura {
    static final String STORAGES = "io.github.manasmods.tensura.storage.TensuraStorages";
    static final String RACES = "io.github.manasmods.manascore.race.api.RaceAPI";
    static final String ENERGY = "io.github.manasmods.tensura.util.EnergyHelper";
    static final String AREA = "io.github.manasmods.tensura.storage.AreaMagiculeHelper";
    static final String SKILLS = "io.github.manasmods.manascore.skill.api.SkillAPI";
    /** Where energy and skills are asked (the tests point these at a stand-in with the same method names). */
    private static String storages = STORAGES, energy = ENERGY, area = AREA, skills = SKILLS;
    private static boolean pretending;
    /**
     * What each nation's soldiers are trained in, in Tensura's own skills (ids read from the 2.0.1.3 jar; every one is a
     * one of its common, extra or intrinsic skills, never a unique one).
     */
    static final String[][] TRAINING = new String[Faction.values().length][];
    static final String[] LORDLY = {"coercion", "thought_acceleration", "magic_sense"};

    static {
        // (Tensura itself gives every creature its whole list of resistances, so those are nothing to teach: seen in its own list of what a soldier knows.)
        TRAINING[Faction.FEDERATION.ordinal()] = new String[]{"self_regeneration", "strengthen_body"};       // monsters heal, and are strong
        TRAINING[Faction.IRONHOLD.ordinal()] = new String[]{"strength", "body_armor"};                       // forge-hardened
        TRAINING[Faction.BRIGHTMOOR.ordinal()] = new String[]{"magic_sense", "danger_sense"};                // adventurers' drill
        TRAINING[Faction.VALEMONT.ordinal()] = new String[]{"strength", "strengthen_body"};                  // the heaviest horse in the world
        TRAINING[Faction.HORDE.ordinal()] = new String[]{};
        TRAINING[Faction.SOLENNE.ordinal()] = new String[]{"magic_sense", "magic_jamming"};                  // the church's answer to sorcery
        TRAINING[Faction.EVERGROVE.ordinal()] = new String[]{"magic_sense", "chant_annulment", "mana_manipulation"};   // sorcerers all
        TRAINING[Faction.FANGMARCH.ordinal()] = new String[]{"strength", "self_regeneration", "danger_sense"};        // strength is the only rank
    }

    /** For the tests: asks a stand-in instead of Tensura (all null: asks Tensura again). */
    public static void pretend(String storagesClass, String energyClass, String areaClass, String skillsClass) {
        pretending = storagesClass != null;
        storages = pretending ? storagesClass : STORAGES;
        energy = pretending ? energyClass : ENERGY;
        area = pretending ? areaClass : AREA;
        skills = pretending ? skillsClass : SKILLS;
    }

    /** Whether energy and skills can be asked at all. */
    public static boolean powers() {
        return pretending || present();
    }
    /** The races a human kingdom takes for people; every other Tensura race is a monster to them. */
    static final Set<String> PEOPLE = Set.of("human", "enlightened_human", "human_saint", "divine_human", "dwarf", "enlightened_dwarf", "dwarf_saint", "divine_dwarf",
            "elf", "enlightened_elf", "elf_saint", "divine_elf");
    /** The races the church of Solenne hunts on sight: the undead, daemon-kind and the fallen. */
    static final Set<String> UNHOLY = Set.of("vampire", "vampire_lord", "vampire_overcomer", "divine_vampire", "wight", "wight_king", "ghoul", "spirit_skeleton", "divine_skeleton",
            "lesser_daemon", "greater_daemon", "arch_daemon", "daemon_lord", "devil_lord", "death_oni", "wicked_oni", "demon_slime");
    private static boolean complained;
    private static Boolean present;

    private Tensura() {}

    public static boolean present() {
        if (present == null) {
            try {
                Class.forName(STORAGES);
                present = true;
            } catch (ClassNotFoundException | LinkageError e) {
                present = false;
            }
        }
        return present;
    }

    /** Somebody's EP, or 0 when Tensura is not on the server (or cannot be asked). */
    public static double ep(LivingEntity entity) {
        return present() ? ep(STORAGES, entity) : 0;
    }

    public static double ep(String storagesClass, LivingEntity entity) {
        try {
            Method from = Class.forName(storagesClass).getMethod("getExistenceFrom", LivingEntity.class);
            Object existence = from.invoke(null, entity);
            if (existence == null) {
                return 0;
            }
            Object ep = from.getReturnType().getMethod("getEP").invoke(existence);
            return ep instanceof Number n && n.doubleValue() > 0 && !Double.isNaN(n.doubleValue()) ? n.doubleValue() : 0;
        } catch (ClassNotFoundException e) {
            return 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("how strong somebody is", e);
            return 0;
        }
    }

    /** How dangerous something is: its EP beside Tensura, else its health times 100 (an iron golem is 10,000). */
    public static double threat(LivingEntity entity) {
        double ep = ep(entity);
        return ep > 0 ? ep : entity.getMaxHealth() * 100;
    }

    /** A player's Tensura race ("slime", "human", "goblin"...), or "" without Tensura or before one is chosen. */
    public static String race(LivingEntity entity) {
        return present() ? race(RACES, entity) : "";
    }

    public static String race(String apiClass, LivingEntity entity) {
        try {
            Method from = Class.forName(apiClass).getMethod("getRaceFrom", LivingEntity.class);
            Object races = from.invoke(null, entity);
            Object race = races == null ? null : from.getReturnType().getMethod("getRace").invoke(races);
            if (!(race instanceof Optional<?> o) || o.isEmpty()) {
                return "";
            }
            Object id = o.get().getClass().getMethod("getRaceId").invoke(o.get());
            return id instanceof Identifier i ? i.getPath() : "";
        } catch (ClassNotFoundException e) {
            return "";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("what race somebody is", e);
            return "";
        }
    }

    /** Whether the nations take this player for a monster. Without Tensura, or with no race yet, nobody is one. */
    public static boolean monster(LivingEntity entity) {
        String race = race(entity);
        return !race.isEmpty() && !PEOPLE.contains(race);
    }

    // ---- magicules, aura and skills (1.3.0) ----

    private static Object existence(LivingEntity entity) throws ReflectiveOperationException {
        return Class.forName(storages).getMethod("getExistenceFrom", LivingEntity.class).invoke(null, entity);
    }

    /** What an existence is declared to be (its interface: the object itself may be of a class that cannot be asked directly). */
    private static Class<?> existing() throws ReflectiveOperationException {
        return Class.forName(storages).getMethod("getExistenceFrom", LivingEntity.class).getReturnType();
    }

    private static double read(LivingEntity entity, String getter) {
        if (!powers()) {
            return 0;
        }
        try {
            Object existence = existence(entity);
            Object v = existence == null ? null : existing().getMethod(getter).invoke(existence);
            return v instanceof Number n && !Double.isNaN(n.doubleValue()) ? n.doubleValue() : 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("for somebody's energy", e);
            return 0;
        }
    }

    private static double most(LivingEntity entity, String getter) {
        if (!powers()) {
            return 0;
        }
        try {
            Object v = Class.forName(energy).getMethod(getter, LivingEntity.class).invoke(null, entity);
            return v instanceof Number n && !Double.isNaN(n.doubleValue()) ? n.doubleValue() : 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("for somebody's greatest energy", e);
            return 0;
        }
    }

    public static double magicule(LivingEntity entity) {
        return read(entity, "getMagicule");
    }

    public static double aura(LivingEntity entity) {
        return read(entity, "getAura");
    }

    public static double maxMagicule(LivingEntity entity) {
        return most(entity, "getMaxMagicule");
    }

    public static double maxAura(LivingEntity entity) {
        return most(entity, "getMaxAura");
    }

    private static boolean write(LivingEntity entity, String setter, double value) {
        try {
            Object existence = existence(entity);
            if (existence == null) {
                return false;
            }
            existing().getMethod(setter, double.class).invoke(existence, value);
            existing().getMethod("markDirty").invoke(existence);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("to change somebody's energy", e);
            return false;
        }
    }

    /** Tensura's own way of striking a soul (read from 2.0.1.3: TensuraDamageHelper.directSpiritualHurt(target, attacker, amount)), or a stand-in's. */
    public static String harm = "io.github.manasmods.tensura.damage.TensuraDamageHelper";

    /** How much soul somebody has left (Tensura's spiritual health); 0 where there is no Tensura. */
    public static double soulHealth(LivingEntity entity) {
        return read(entity, "getSpiritualHealth");
    }

    /** Strikes somebody's soul by Tensura's own rules (its immunities, resistances and enchantment all count). False where there is no Tensura, or the soul was spared. */
    public static boolean soul(LivingEntity target, Entity attacker, float amount) {
        if (!powers()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(Class.forName(harm).getMethod("directSpiritualHurt", LivingEntity.class, Entity.class, float.class).invoke(null, target, attacker, amount));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("to strike a soul", e);
            return false;
        }
    }

    /**
     * Takes magicules from somebody for a spell. Never the last of them: Tensura puts whoever has none to sleep.
     * True if it was paid, and always true where there is no Tensura (a spell costs nothing there).
     */
    public static boolean spend(LivingEntity entity, double amount) {
        if (!powers()) {
            return true;
        }
        double have = magicule(entity);
        if (maxMagicule(entity) <= 0) {
            return true;   // something Tensura keeps no energy for
        }
        return have - amount >= 1 && write(entity, "setMagicule", have - amount);
    }

    /** Takes aura from somebody for a feat of arms (aura is what Tensura's battle arts are paid in). Never the last of it. True if it was paid; false where there is no Tensura. */
    public static boolean exert(LivingEntity entity, double amount) {
        if (!powers()) {
            return false;
        }
        double have = aura(entity);
        return have - amount >= 1 && write(entity, "setAura", have - amount);
    }

    /** A spell is paid for out of the magicules of the land where the caster stands if it has them to give, and out of the caster's own if not. */
    public static boolean draw(LivingEntity entity, double amount) {
        if (!powers()) {
            return true;
        }
        try {
            Object took = Class.forName(area).getMethod("consumeMagicule", LivingEntity.class, double.class).invoke(null, entity, amount);
            if (Boolean.TRUE.equals(took)) {
                return true;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("for the land's magicules", e);
        }
        return spend(entity, amount);
    }

    /** Gives back a share of somebody's greatest magicules and aura (1 is all of it). Never over the greatest: too much aura drives its owner mad. */
    public static boolean restore(LivingEntity entity, double share) {
        if (!powers()) {
            return false;
        }
        boolean any = false;
        double maxM = maxMagicule(entity), m = magicule(entity), maxA = maxAura(entity), a = aura(entity);
        if (maxM > 0 && m < maxM) {
            any |= write(entity, "setMagicule", Math.min(maxM, m + maxM * share));
        }
        if (maxA > 0 && a < maxA) {
            any |= write(entity, "setAura", Math.min(maxA, a + maxA * share));
        }
        return any;
    }

    /** Makes somebody so many times what its kind is in magicules and aura (a captain is no common soldier), and fills it up. Tensura then counts its EP, and pays for its death, accordingly. */
    public static boolean empower(LivingEntity entity, double times) {
        if (!powers()) {
            return false;
        }
        try {
            double maxM = maxMagicule(entity) * times, maxA = maxAura(entity) * times;
            Class<?> helper = Class.forName(energy);
            if (maxM > 0) {
                helper.getMethod("setMaxMagicule", LivingEntity.class, double.class).invoke(null, entity, maxM);
                write(entity, "setMagicule", maxM);
            }
            if (maxA > 0) {
                helper.getMethod("setMaxAura", LivingEntity.class, double.class).invoke(null, entity, maxA);
                write(entity, "setAura", maxA);
            }
            return maxM > 0 || maxA > 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("to make a captain of somebody", e);
            return false;
        }
    }

    private static Object skillsOf(LivingEntity entity) throws ReflectiveOperationException {
        return Class.forName(skills).getMethod("getSkillsFrom", LivingEntity.class).invoke(null, entity);
    }

    private static Method open(Object on, String name, Class<?>... args) throws ReflectiveOperationException {
        for (Class<?> c = on.getClass(); c != null; c = c.getSuperclass()) {
            for (Class<?> i : c.getInterfaces()) {
                try {
                    return i.getMethod(name, args);
                } catch (NoSuchMethodException ignored) {
                    // look further up
                }
            }
        }
        Method m = on.getClass().getMethod(name, args);
        m.setAccessible(true);
        return m;
    }

    /** Teaches somebody one of Tensura's skills by its id ("magic_resistance"). True if it knows it afterwards. */
    public static boolean learn(LivingEntity entity, String skill) {
        if (!powers()) {
            return false;
        }
        try {
            Object mine = skillsOf(entity);
            if (mine == null) {
                return false;
            }
            Identifier id = Identifier.of("tensura", skill);
            if (((Optional<?>) open(mine, "getSkill", Identifier.class).invoke(mine, id)).isPresent()) {
                return true;
            }
            open(mine, "learnSkill", Identifier.class).invoke(mine, id);
            return ((Optional<?>) open(mine, "getSkill", Identifier.class).invoke(mine, id)).isPresent();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("to teach somebody " + skill, e);
            return false;
        }
    }

    public static boolean knows(LivingEntity entity, String skill) {
        if (!powers()) {
            return false;
        }
        try {
            Object mine = skillsOf(entity);
            return mine != null && ((Optional<?>) open(mine, "getSkill", Identifier.class).invoke(mine, Identifier.of("tensura", skill))).isPresent();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** Every skill somebody has, by Tensura's own list (for the log). */
    public static java.util.List<String> known(LivingEntity entity) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (powers()) {
            try {
                Object mine = skillsOf(entity);
                for (Object instance : (java.util.Collection<?>) open(mine, "getLearnedSkills").invoke(mine)) {
                    Object id = instance.getClass().getMethod("getSkillId").invoke(instance);
                    out.add(id instanceof Identifier i ? i.getPath() : String.valueOf(id));
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                out.add("? " + e);
            }
        }
        return out;
    }

    /** A soldier's training: the Tensura skills of its nation (and, for the head of a nation, a lord's wards besides). How many it now knows. */
    public static int train(LivingEntity entity, Faction nation, boolean lord) {
        int known = 0;
        if (powers() && nation != null) {
            // Tensura takes the price of a skill out of its learner's greatest magicules (seen beside the real mod: three skills left an
            // elf a third of hers). A soldier was trained long ago and has long since made that good: it is put back.
            double was = maxMagicule(entity);
            try {
                known = teach(entity, nation, lord);
            } finally {
                if (was > 0 && maxMagicule(entity) < was) {
                    try {
                        Class.forName(energy).getMethod("setMaxMagicule", LivingEntity.class, double.class).invoke(null, entity, was);
                        write(entity, "setMagicule", was);
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                        complain("to make good a soldier's magicules", e);
                    }
                }
            }
        }
        return known;
    }

    /**
     * A skill given as a gift. Tensura makes whoever learns a skill pay for it out of their greatest magicules, and refuses those who
     * cannot (seen beside the real mod: a player with 50 magicules could be taught a battle art but no skill). The giver pays instead:
     * the pupil is lent the magicules for the moment of learning, and is left with exactly what they had. True if they know it afterwards.
     */
    public static boolean grant(LivingEntity pupil, String skill) {
        if (!powers()) {
            return false;
        }
        if (knows(pupil, skill)) {
            return true;
        }
        double was = maxMagicule(pupil), had = magicule(pupil);
        try {
            Class<?> helper = Class.forName(energy);
            try {
                helper.getMethod("setMaxMagicule", LivingEntity.class, double.class).invoke(null, pupil, was + 2000000);
                write(pupil, "setMagicule", was + 2000000);
                return learn(pupil, skill);
            } finally {
                helper.getMethod("setMaxMagicule", LivingEntity.class, double.class).invoke(null, pupil, was);
                write(pupil, "setMagicule", Math.min(had, was));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("to give somebody " + skill, e);
            return knows(pupil, skill);
        }
    }

    /** Teaches somebody a list of Tensura's skills without it costing them their magicules (see train). How many of them it now knows. */
    public static int school(LivingEntity entity, String... skills) {
        int known = 0;
        if (powers()) {
            double was = maxMagicule(entity);
            try {
                for (String skill : skills) {
                    known += learn(entity, skill) ? 1 : 0;
                }
            } finally {
                if (was > 0 && maxMagicule(entity) < was) {
                    try {
                        Class.forName(energy).getMethod("setMaxMagicule", LivingEntity.class, double.class).invoke(null, entity, was);
                        write(entity, "setMagicule", was);
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                        complain("to make good a legend's magicules", e);
                    }
                }
            }
        }
        return known;
    }

    private static int teach(LivingEntity entity, Faction nation, boolean lord) {
        int known = 0;
        {
            for (String skill : TRAINING[nation.ordinal()]) {
                known += learn(entity, skill) ? 1 : 0;
            }
            if (lord) {
                for (String skill : LORDLY) {
                    known += learn(entity, skill) ? 1 : 0;
                }
            }
        }
        return known;
    }

    private static void complain(String what, Throwable e) {
        if (!complained) {
            complained = true;
            LivingWorld.LOG.warn("Could not ask Tensura {} ({}); the world will treat everyone alike", what, e.toString());
        }
    }

    /** A Tensura item, or the fallback where there is no such item. */
    public static ItemStack item(String id, int count, ItemStack fallback) {
        Optional<Item> item = Registries.ITEM.getOrEmpty(Identifier.of("tensura", id));
        return item.map(i -> new ItemStack(i, Math.min(count, i.getMaxCount()))).orElse(fallback);
    }

    /** Money: Tensura's bronze, silver and gold coins (100 to 1) where it is installed, emeralds and gold where it is not. */
    public static ItemStack coins(int bronze) {
        if (Registries.ITEM.containsId(Identifier.of("tensura", "bronze_coin"))) {
            return bronze >= 10000 ? item("gold_coin", bronze / 10000, ItemStack.EMPTY) : bronze >= 100 ? item("silver_coin", bronze / 100, ItemStack.EMPTY)
                    : item("bronze_coin", Math.max(1, bronze), ItemStack.EMPTY);
        }
        return bronze >= 2000 ? new ItemStack(Items.EMERALD_BLOCK, Math.min(64, bronze / 2000)) : new ItemStack(Items.EMERALD, Math.max(1, Math.min(64, bronze / 25)));
    }

    /** The coin a shop of this price class takes: 0 small change, 1 a fair sum, 2 a fortune. */
    public static Item coin(int tier) {
        String id = tier <= 0 ? "bronze_coin" : tier == 1 ? "silver_coin" : "gold_coin";
        return Registries.ITEM.getOrEmpty(Identifier.of("tensura", id)).orElse(tier <= 0 ? Items.IRON_NUGGET : tier == 1 ? Items.EMERALD : Items.EMERALD_BLOCK);
    }

    /** One of Tensura's own creatures by id ("goblin", "dwarf"), ready to place, or null where there is none. */
    public static Entity creature(ServerWorld world, String id) {
        Optional<EntityType<?>> type = Registries.ENTITY_TYPE.getOrEmpty(Identifier.of("tensura", id));
        try {
            return type.isPresent() ? type.get().create(world) : null;
        } catch (RuntimeException | LinkageError e) {
            complain("for a " + id, e);
            return null;
        }
    }

    /** Every Tensura item and creature this mod names (read from tensura-fabric 2.0.1.3). */
    static final String[] ITEMS = {"bronze_coin", "silver_coin", "gold_coin", "cooked_spear_toro_meat", "full_potion", "hell_moth_silk", "high_magisteel_ingot", "high_potion",
            "hipokute_grass", "hipokute_seeds", "iron_katana", "kunai", "low_magisteel_ingot", "low_magisteel_katana", "low_potion", "magic_ore_shard", "magic_stone", "mithril_ingot",
            "monster_leather_chestplate_c", "monster_leather_chestplate_d", "monster_leather_d", "pure_magisteel_ingot", "spider_fang",
            // Valemont
            "iron_long_sword", "iron_great_sword", "low_magisteel_long_sword", "war_bow", "pouch_d",
            // Solenne
            "silver_ingot", "raw_silver", "silver_sword", "silver_long_sword", "silver_chestplate", "silver_helmet", "silver_apple", "magic_bottle", "revival_elixir",
            // Evergrove
            "short_bow", "long_bow", "invisible_arrow", "low_magic_staff", "medium_magic_staff", "low_arcane_potion", "medium_arcane_potion", "low_quality_magic_crystal",
            "medium_quality_magic_crystal", "unbound_tome", "wind_elemental_shard", "water_elemental_shard", "mithril_short_sword",
            // Fangmarch
            "iron_spear", "beast_horn", "beast_horn_spear", "blade_tiger_steak", "blade_tiger_tail", "cattledeer_steak", "cattledeer_beef", "bucket_of_cattledeer_milk",
            "monster_leather_c", "monster_leather_chestplate_b", "monster_saddle", "giant_bat_wing",
            // The master smith's forge (1.4.0)
            "adamantite_ingot", "hihiirokane_ingot", "pure_magisteel_katana", "adamantite_katana", "hihiirokane_katana", "adamantite_chestplate",
            // What the wild creatures leave (1.8.0)
            "high_quality_magic_crystal", "monster_leather_b", "sticky_thread", "earth_elemental_shard"};
    static final String[] CREATURES = {"armorsaurus", "black_spider", "blade_tiger", "charybdis", "direwolf", "dwarf", "evil_centipede", "giant_ant", "giant_bat", "goblin",
            "greater_daemon", "horned_rabbit", "hound_dog", "knight_spider", "lesser_daemon", "lizardman", "metal_slime", "orc", "orc_disaster", "orc_lord", "pegasus", "slime",
            "tempest_serpent", "unicorn", "winged_cat", "cattledeer", "hover_lizard"};

    /** Tensura's labyrinth stone, of which the Labyrinth's floors are built. */
    static final String[] BLOCKS = {"labyrinth_bricks", "labyrinth_stone", "dark_labyrinth_bricks", "dark_labyrinth_stone", "cream_labyrinth_bricks", "cream_labyrinth_stone"};

    /**
     * Said once in the log when a server starts beside Tensura: whether everything this mod asks of it is there.
     * A Tensura update that renames something shows up here as a name, instead of as a shop quietly selling iron.
     */
    public static String report() {
        if (!present()) {
            return "Tensura is not on this server: coins are emeralds, goods are the plain game's";
        }
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String id : ITEMS) {
            if (!Registries.ITEM.containsId(Identifier.of("tensura", id))) {
                missing.add("item " + id);
            }
        }
        for (String id : CREATURES) {
            if (!Registries.ENTITY_TYPE.containsId(Identifier.of("tensura", id))) {
                missing.add("creature " + id);
            }
        }
        for (String id : BLOCKS) {
            if (!Registries.BLOCK.containsId(Identifier.of("tensura", id))) {
                missing.add("block " + id);
            }
        }
        try {
            Class.forName(STORAGES).getMethod("getExistenceFrom", LivingEntity.class).getReturnType().getMethod("getEP");
        } catch (ReflectiveOperationException | LinkageError e) {
            missing.add("EP (" + e + ")");
        }
        try {
            Class.forName(RACES).getMethod("getRaceFrom", LivingEntity.class).getReturnType().getMethod("getRace");
        } catch (ReflectiveOperationException | LinkageError e) {
            missing.add("races (" + e + ")");
        }
        try {
            Class<?> existence = Class.forName(STORAGES).getMethod("getExistenceFrom", LivingEntity.class).getReturnType();
            existence.getMethod("getMagicule");
            existence.getMethod("setMagicule", double.class);
            existence.getMethod("getAura");
            existence.getMethod("setAura", double.class);
            existence.getMethod("markDirty");
            Class<?> helper = Class.forName(ENERGY);
            helper.getMethod("getMaxMagicule", LivingEntity.class);
            helper.getMethod("getMaxAura", LivingEntity.class);
            helper.getMethod("setMaxMagicule", LivingEntity.class, double.class);
            helper.getMethod("setMaxAura", LivingEntity.class, double.class);
            Class.forName(AREA).getMethod("consumeMagicule", LivingEntity.class, double.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            missing.add("magicules and aura (" + e + ")");
        }
        try {
            Class<?> mine = Class.forName(SKILLS).getMethod("getSkillsFrom", LivingEntity.class).getReturnType();
            mine.getMethod("learnSkill", Identifier.class);
            mine.getMethod("getSkill", Identifier.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            missing.add("skills (" + e + ")");
        }
        return missing.isEmpty() ? "Tensura check: all " + ITEMS.length + " items, " + CREATURES.length + " creatures, " + BLOCKS.length + " labyrinth blocks, EP, races, magicules, aura and skills found"
                : "Tensura check: NOT FOUND in this Tensura (the plain game's stand-in is used instead): " + String.join(", ", missing);
    }
}
