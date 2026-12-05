package zavi.psychotokens;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The mod's settings, kept in config/psychotokens.json so the host can
 * change drop rates and what the shop sells without touching the mod.
 */
public class Config {
    /** One thing the shop sells. */
    public static class Offer {
        public String item = "minecraft:diamond"; // item id, from the game or any mod
        public int count = 1;                      // how many you get
        public int price = 1;                      // how many tokens it costs

        public Offer() {}

        public Offer(String item, int count, int price) {
            this.item = item;
            this.count = count;
            this.price = price;
        }
    }

    /**
     * Ice and Fire's hostile creatures that the game files as animals
     * (ids read from IceAndFire Community Edition 2.0-beta.15). Its other
     * monsters (cyclops, siren, troll, the dread mobs) are
     * filed as monsters and need no mention.
     */
    static final List<String> ICE_FIRE_MONSTERS = List.of("iceandfire:sea_serpent", "iceandfire:deathworm", "iceandfire:cockatrice");
    /** Ice and Fire's dragons: bosses, at the owner's request. A tamed one never counts. */
    static final List<String> ICE_FIRE_BOSSES = List.of("iceandfire:fire_dragon", "iceandfire:ice_dragon", "iceandfire:lightning_dragon");
    private static final List<String> ALSO_DROP_FROM = join(List.of("tensura"), ICE_FIRE_MONSTERS);
    /** More Ice and Fire bosses, added in 1.6.1 at the owner's request. */
    static final List<String> ICE_FIRE_MORE_BOSSES = List.of("iceandfire:hydra", "iceandfire:gorgon");
    /**
     * The four bosses of Bosses of Mass Destruction, added in 1.9.0 at the
     * owner's request (ids read from BOMD 1.10.2 for 1.21.1).
     */
    static final List<String> BOMD_BOSSES = List.of("bosses_of_mass_destruction:lich", "bosses_of_mass_destruction:obsidilith",
            "bosses_of_mass_destruction:gauntlet", "bosses_of_mass_destruction:void_blossom");
    private static final List<String> BOSS_MOBS = join(join(ICE_FIRE_BOSSES, ICE_FIRE_MORE_BOSSES), BOMD_BOSSES);

    private static List<String> join(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        out.addAll(b);
        return List.copyOf(out);
    }

    /** Chance (0 to 1) that a hostile mob killed by a player drops a token. */
    public double dropChance = 0.02;
    /**
     * A different chance in particular dimensions, by id. The Nether
     * starts at twice the usual, to make it worth the trip.
     */
    public java.util.Map<String, Double> dropChanceIn = new java.util.LinkedHashMap<>(java.util.Map.of("minecraft:the_nether", 0.04));
    /** Tokens dropped for certain by a boss (wither, ender dragon, warden, elder guardian). */
    public int bossTokens = 5;
    /**
     * Mobs that count as monsters although the game does not file them
     * that way: a whole mod ("tensura") or one kind ("tensura:goblin").
     * Tensura's mobs are built as tameable creatures, so without this
     * they would never drop a token. A mob somebody has tamed never counts.
     */
    public List<String> alsoDropFrom = new ArrayList<>(ALSO_DROP_FROM);
    /** Extra bosses, by kind ("tensura:orc_disaster"): each always drops bossTokens, like the wither. */
    public List<String> bossMobs = new ArrayList<>(BOSS_MOBS);
    /**
     * Bosses that grow with the Tensura power (EP) of the players fighting
     * them: a whole mod ("bosses_of_mass_destruction") or one kind. Empty
     * for none. Does nothing on a server without Tensura.
     */
    public List<String> scaledBosses = new ArrayList<>(List.of("bosses_of_mass_destruction", "minecraft:wither"));
    /** A player at or under this EP meets those bosses as they ordinarily are. */
    public double bossScalingStartEP = 10000;
    /** For every doubling of EP past that, the boss gains this share of its health (0.5 is half as much again)... */
    public double bossScalingHealth = 0.5;
    /** ...and hits this share harder. */
    public double bossScalingDamage = 0.25;
    /** The most times its ordinary health or damage a boss can reach. */
    public double bossScalingMost = 8;
    /**
     * Chance (0 to 1) that a Psycho Death Note really works: that the
     * player whose name was written is the one eaten, instead of the
     * writer. Only when that name is a player who is online. 0 for never.
     */
    public double deathNoteKillChance = 0.1;
    /**
     * Psycho invasions: about how many minutes pass, for each player,
     * between visits from the little Psychos (a big head opens near them,
     * the little ones hop out, wander about for 3 to 10 seconds and hop
     * back in, leaving a few tokens; harmless).
     * Each gap is anything from half to one and a half times this. 0 for never.
     */
    public double invasionEveryMinutes = 30;
    /** How many little Psychos come on a visit (1 to 24). */
    public int invasionMinis = 10;
    /** Tokens the Psychos leave behind when a visit ends: a random number from the first to the second. Both 0 for none. */
    public int invasionTokensMin = 1;
    public int invasionTokensMax = 5;
    /** What one pull of the pet gacha costs, in tokens (ten pulls cost ten times this). A Psycho Pet Capsule pays for one pull. */
    public int gachaPrice = 5;
    /** The chance (0 to 1) of each kind of pet from a pull; what is left over is the chance of a Common one. */
    public double petChanceRare = 0.23;
    public double petChanceEpic = 0.06;
    public double petChanceLegendary = 0.009;
    public double petChanceMythic = 0.001;
    /** Whether pets fetch things lying near their player into the pet storage (each player can also turn it off for themselves). */
    public boolean petsFetchItems = true;
    /** Whether pets call out when a monster comes near. */
    public boolean petsWarnOfMonsters = true;
    /** Whether a player's pet stays behind at their grave when they die, with the pet storage locked until they go back and click it. */
    public boolean petGraves = true;
    /** Whether the player is told in chat when a token drops for them. */
    public boolean announceDrops = true;
    /** How many death points are saved for each player (1 to 9); Psycho Death can warp to any of them. */
    public int deathPointsKept = 5;
    /** Title of the shop window. */
    public String shopTitle = "Psycho Shop";
    /** Which version of the mod last wrote this file; lets a newer version change the shop once. */
    public int configVersion = 0;
    /** What the shop sells, in the order shown. Up to 45 offers. An item is a game or mod item id, or psychotokens:psycho_death, psycho_home, psycho_summon, psycho_portal or psycho_death_note. */
    public List<Offer> shop = new ArrayList<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("psychotokens.json");
    }

    static Config defaults() {
        Config c = new Config();
        c.shop.add(new Offer(Warp.Kind.DEATH.shopId(), 1, 1));
        c.shop.add(new Offer(Warp.Kind.HOME.shopId(), 1, 1));
        c.shop.add(new Offer(Warp.Kind.SUMMON.shopId(), 1, 5));
        c.shop.add(new Offer(Warp.Kind.PORTAL.shopId(), 1, 10));
        c.shop.add(new Offer(DeathNote.SHOP_ID, 1, 3));
        capsulesOnSale(c);
        c.configVersion = 11;
        return c;
    }

    /**
     * Brings a settings file written by an older version up to date, once.
     * Before version 3 the shop is cleared (1.2.2 left only the warp on
     * sale). Version 4 (1.3.0) replaces the single Psycho Warp with Psycho
     * Death and Psycho Home at 1 token each. Version 5 (1.5.0) adds Psycho
     * Summon for 5 and Psycho Portal for 10. Offers the host added
     * themselves are left alone. Version 6 (1.6.0) adds Ice and Fire's
     * dragons to bossMobs and its other hostile creatures the game files
     * as animals to alsoDropFrom. Version 7 (1.6.1) adds its hydra and
     * gorgon to bossMobs. Version 8 (1.7.0) puts the Psycho Death Note on
     * sale for 3, at the end of the shop. Version 9 (1.9.0) adds the four
     * bosses of Bosses of Mass Destruction to bossMobs. Version 10 (1.10.0)
     * adds the wither to scaledBosses. What the host listed stays. Returns whether anything changed.
     */
    static boolean upgrade(Config c) {
        if (c.configVersion >= 11) {
            return false;
        }
        if (c.configVersion < 5) {
            upgradeShop(c);
        }
        if (c.alsoDropFrom == null) {
            c.alsoDropFrom = new ArrayList<>();
        }
        if (c.bossMobs == null) {
            c.bossMobs = new ArrayList<>();
        }
        if (c.configVersion < 6) {
            addMissing(c.alsoDropFrom, ICE_FIRE_MONSTERS);
            addMissing(c.bossMobs, ICE_FIRE_BOSSES);
        }
        if (c.configVersion < 7) {
            addMissing(c.bossMobs, ICE_FIRE_MORE_BOSSES);
        }
        if (c.configVersion < 8) {
            noteOnSale(c);
        }
        if (c.configVersion < 9) {
            addMissing(c.bossMobs, BOMD_BOSSES);
        }
        if (c.scaledBosses == null) {
            c.scaledBosses = new ArrayList<>(List.of("bosses_of_mass_destruction"));
        }
        if (c.configVersion < 10) {
            addMissing(c.scaledBosses, List.of("minecraft:wither"));
        }
        capsulesOnSale(c); // version 11 (1.11.0): Psycho Pet Capsules go on sale
        c.configVersion = 11;
        return true;
    }

    /** One capsule for 5 and ten for 50, at the end of the shop, unless it sells capsules already. */
    private static void capsulesOnSale(Config c) {
        for (Offer o : c.shop) {
            if (o != null && zavi.psychotokens.pets.PetGacha.SHOP_ID.equals(o.item == null ? "" : o.item.trim())) {
                return;
            }
        }
        c.shop.add(new Offer(zavi.psychotokens.pets.PetGacha.SHOP_ID, 1, 5));
        c.shop.add(new Offer(zavi.psychotokens.pets.PetGacha.SHOP_ID, 10, 50));
    }

    private static void noteOnSale(Config c) {
        for (Offer o : c.shop) {
            if (o != null && DeathNote.SHOP_ID.equals(o.item == null ? "" : o.item.trim())) {
                return;
            }
        }
        c.shop.add(new Offer(DeathNote.SHOP_ID, 1, 3));
    }

    private static void addMissing(List<String> list, List<String> wanted) {
        for (String w : wanted) {
            if (list.stream().noneMatch(have -> have != null && have.trim().equalsIgnoreCase(w))) {
                list.add(w);
            }
        }
    }

    private static void upgradeShop(Config c) {
        if (c.configVersion < 3) {
            c.shop.clear();
        }
        c.shop.removeIf(o -> o == null || Warp.OLD_SHOP_ID.equals(o.item == null ? "" : o.item.trim()));
        int at = 0;
        if (c.configVersion < 4) {
            at = putOnSale(c, at, Warp.Kind.DEATH, 1);
            at = putOnSale(c, at, Warp.Kind.HOME, 1);
        } else {
            for (Offer o : c.shop) { // the new ones go after the warps already there
                if (Warp.fromShopId(o.item) != null) {
                    at = c.shop.indexOf(o) + 1;
                }
            }
        }
        at = putOnSale(c, at, Warp.Kind.SUMMON, 5);
        putOnSale(c, at, Warp.Kind.PORTAL, 10);
    }

    /** Adds an offer for a warp at a place in the shop unless it is on sale already; returns the place after it. */
    private static int putOnSale(Config c, int at, Warp.Kind kind, int price) {
        for (int i = 0; i < c.shop.size(); i++) {
            if (Warp.fromShopId(c.shop.get(i).item) == kind) {
                return Math.max(at, i + 1);
            }
        }
        c.shop.add(Math.min(at, c.shop.size()), new Offer(kind.shopId(), 1, price));
        return at + 1;
    }

    /** For the tests. */
    public static boolean upgradeForTest(Config c) {
        return upgrade(c);
    }

    /** Reads settings from the file's text and tidies them; null if the file is empty. */
    static Config parse(String text) {
        Config c = GSON.fromJson(text, Config.class);
        if (c == null) {
            return null;
        }
        if (c.shop == null) {
            c.shop = new ArrayList<>();
        }
        c.dropChance = Math.max(0, Math.min(1, c.dropChance));
        c.bossTokens = Math.max(0, Math.min(64, c.bossTokens));
        c.deathNoteKillChance = Math.max(0, Math.min(1, c.deathNoteKillChance));
        c.gachaPrice = Math.max(0, Math.min(640, c.gachaPrice));
        c.petChanceMythic = Math.max(0, Math.min(1, c.petChanceMythic));
        c.petChanceLegendary = Math.max(0, Math.min(1 - c.petChanceMythic, c.petChanceLegendary));
        c.petChanceEpic = Math.max(0, Math.min(1 - c.petChanceMythic - c.petChanceLegendary, c.petChanceEpic));
        c.petChanceRare = Math.max(0, Math.min(1 - c.petChanceMythic - c.petChanceLegendary - c.petChanceEpic, c.petChanceRare));
        c.invasionEveryMinutes = Math.max(0, Math.min(100000, c.invasionEveryMinutes));
        c.invasionMinis = Math.max(1, Math.min(24, c.invasionMinis));
        c.invasionTokensMin = Math.max(0, Math.min(64, c.invasionTokensMin));
        c.invasionTokensMax = Math.max(c.invasionTokensMin, Math.min(64, c.invasionTokensMax));
        if (c.alsoDropFrom == null) {
            c.alsoDropFrom = new ArrayList<>();
        }
        if (c.bossMobs == null) {
            c.bossMobs = new ArrayList<>();
        }
        if (c.scaledBosses == null) {
            c.scaledBosses = new ArrayList<>();
        }
        if (c.dropChanceIn == null) {
            c.dropChanceIn = new java.util.LinkedHashMap<>();
        }
        c.dropChanceIn.replaceAll((dimension, chance) -> chance == null ? c.dropChance : Math.max(0, Math.min(1, chance)));
        c.bossScalingStartEP = Math.max(1, c.bossScalingStartEP);
        c.bossScalingHealth = Math.max(0, Math.min(100, c.bossScalingHealth));
        c.bossScalingDamage = Math.max(0, Math.min(100, c.bossScalingDamage));
        c.bossScalingMost = Math.max(1, Math.min(1000, c.bossScalingMost));
        c.deathPointsKept = Math.max(1, Math.min(Deaths.MOST, c.deathPointsKept));
        if (c.shopTitle == null || c.shopTitle.isBlank()) {
            c.shopTitle = "Psycho Shop";
        }
        return c;
    }

    /**
     * What the file should be rewritten as, or null to leave it alone. It
     * is rewritten when an older version's shop was brought up to date, or
     * when the file lacks a setting a newer version added: the setting is
     * then written out with its usual value, so the host can see it is
     * there and change it. The host's own values are never touched.
     */
    static String rewritten(String text, Config c) {
        boolean changed = upgrade(c);
        com.google.gson.JsonObject inFile = com.google.gson.JsonParser.parseString(text).getAsJsonObject();
        for (String setting : GSON.toJsonTree(c).getAsJsonObject().keySet()) {
            changed = changed || !inFile.has(setting);
        }
        return changed ? GSON.toJson(c) : null;
    }

    /** For the tests: the text a settings file would be rewritten as when read, or null if it is left alone. */
    public static String rewrittenForTest(String text) {
        return rewritten(text, parse(text));
    }

    /** Reads the settings, writing the default file the first time. A broken file falls back to the defaults. */
    public static Config load() {
        Path p = path();
        try {
            if (Files.notExists(p)) {
                Config c = defaults();
                Files.createDirectories(p.getParent());
                Files.writeString(p, GSON.toJson(c), StandardCharsets.UTF_8);
                return c;
            }
            String text = Files.readString(p, StandardCharsets.UTF_8);
            Config c = parse(text);
            if (c == null) {
                return defaults();
            }
            String rewritten = rewritten(text, c);
            if (rewritten != null) {
                Files.writeString(p, rewritten, StandardCharsets.UTF_8);
            }
            return c;
        } catch (IOException | RuntimeException e) {
            PsychoTokens.LOG.error("Could not read {} ({}); using the default settings", p, e.toString());
            return defaults();
        }
    }
}
