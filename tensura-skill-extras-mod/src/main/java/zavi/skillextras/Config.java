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
     * gets the new pace once, and its old cost and bonus settings are dropped. 3 and 4 (mods 1.3.0 and 1.4.0) were
     * for the Living Armor race, which left this mod in 2.0.0 for a mod of its own: 5 only marks that, and
     * the old armor settings in a file are simply dropped when it is next written.
     */
    public int configVersion = VERSION;
    static final int VERSION = 5;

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
        possessionBattleUpTo = clamp(possessionBattleUpTo, 0, 100);
        possessionInstantBelow = clamp(possessionInstantBelow, 0, 100);
        possessionTurnSeconds = clamp(possessionTurnSeconds, 2, 600);
        possessionLossPercent = clamp(possessionLossPercent, 0, 100);
        possessionCooldownSeconds = (int) clamp(possessionCooldownSeconds, 0, 86400);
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
