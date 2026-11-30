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

    /** Chance (0 to 1) that a hostile mob killed by a player drops a token. */
    public double dropChance = 0.02;
    /** Tokens dropped for certain by a boss (wither, ender dragon, warden, elder guardian). */
    public int bossTokens = 5;
    /** Whether the player is told in chat when a token drops for them. */
    public boolean announceDrops = true;
    /** Title of the shop window. */
    public String shopTitle = "Psycho Shop";
    /** Which version of the mod last wrote this file; lets newer versions add their new offers once. */
    public int configVersion = 0;
    /** What the shop sells, in the order shown. Up to 45 offers. An item is a game or mod item id, or psychotokens:psycho_warp. */
    public List<Offer> shop = new ArrayList<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("psychotokens.json");
    }

    static Config defaults() {
        Config c = new Config();
        c.shop.add(new Offer("minecraft:cooked_beef", 16, 1));
        c.shop.add(new Offer("minecraft:golden_carrot", 16, 1));
        c.shop.add(new Offer("minecraft:experience_bottle", 16, 1));
        c.shop.add(new Offer("minecraft:ender_pearl", 8, 1));
        c.shop.add(new Offer("minecraft:iron_ingot", 16, 1));
        c.shop.add(new Offer("minecraft:gold_ingot", 16, 2));
        c.shop.add(new Offer("minecraft:diamond", 4, 3));
        c.shop.add(new Offer("minecraft:emerald", 16, 2));
        c.shop.add(new Offer("minecraft:golden_apple", 2, 3));
        c.shop.add(new Offer("minecraft:name_tag", 1, 2));
        c.shop.add(new Offer("minecraft:saddle", 1, 2));
        c.shop.add(new Offer("minecraft:netherite_scrap", 1, 6));
        c.shop.add(new Offer("minecraft:totem_of_undying", 1, 8));
        c.shop.add(new Offer("minecraft:enchanted_golden_apple", 1, 12));
        c.shop.add(new Offer("minecraft:elytra", 1, 30));
        c.shop.add(0, new Offer(Warp.SHOP_ID, 1, 5));
        c.configVersion = 2;
        return c;
    }

    /**
     * Brings a settings file written by an older version up to date: the
     * Psycho Warp is put on sale, once, without touching the host's other
     * offers. Returns whether anything changed.
     */
    static boolean upgrade(Config c) {
        if (c.configVersion >= 2) {
            return false;
        }
        boolean has = false;
        for (Offer o : c.shop) {
            has = has || (o != null && Warp.SHOP_ID.equals(o.item));
        }
        if (!has) {
            c.shop.add(0, new Offer(Warp.SHOP_ID, 1, 5));
        }
        c.configVersion = 2;
        return true;
    }

    /** For the tests. */
    public static boolean upgradeForTest(Config c) {
        return upgrade(c);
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
            Config c = GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), Config.class);
            if (c == null) {
                return defaults();
            }
            if (c.shop == null) {
                c.shop = new ArrayList<>();
            }
            c.dropChance = Math.max(0, Math.min(1, c.dropChance));
            c.bossTokens = Math.max(0, Math.min(64, c.bossTokens));
            if (c.shopTitle == null || c.shopTitle.isBlank()) {
                c.shopTitle = "Psycho Shop";
            }
            if (upgrade(c)) {
                Files.writeString(p, GSON.toJson(c), StandardCharsets.UTF_8);
            }
            return c;
        } catch (IOException | RuntimeException e) {
            PsychoTokens.LOG.error("Could not read {} ({}); using the default settings", p, e.toString());
            return defaults();
        }
    }
}
