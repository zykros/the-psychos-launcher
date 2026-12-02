package zavi.skillextras;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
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
    // Energy Regeneration
    /** How much faster aura comes back while the skill is on: 1.0 is "as much again" (twice as fast). */
    public double auraRegenBonus = 1.0;
    /** The same for magicules. */
    public double magiculeRegenBonus = 1.0;
    /** Both bonuses are multiplied by this once the skill is mastered. */
    public double masteredRegenMultiplier = 2.0;

    // Aura Pressure
    /** How far the aura reaches the moment it is unleashed, in blocks. */
    public double pressureStartRadius = 3.0;
    /** How far it reaches once fully grown. */
    public double pressureMaxRadius = 12.0;
    /** How long the key must be held for the aura to grow to full size. */
    public double pressureGrowSeconds = 10.0;
    /** How long the key must be held before everything inside stands still. */
    public double pressureStopSeconds = 8.0;
    /** What it costs each second when just unleashed, as a percentage of the user's maximum aura. */
    public double pressureCostPercentStart = 1.0;
    /** What it costs each second at full size. */
    public double pressureCostPercentFull = 4.0;
    /**
     * The least it costs each second, however small the user's aura: this much when just unleashed...
     * (A young slime gets about 10 aura back every second by itself, 20 with Energy Regeneration on,
     * so anything less than that would make the skill free for them.)
     */
    public double pressureCostMinimumStart = 25.0;
    /** ...and this much at full size. */
    public double pressureCostMinimumFull = 60.0;
    /** How long before it can be used again after letting go. */
    public double pressureCooldownSeconds = 10.0;
    /** The same, once the skill is mastered. */
    public double pressureCooldownSecondsMastered = 5.0;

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
                Config read = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Config.class);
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
        auraRegenBonus = clamp(auraRegenBonus, 0, 100);
        magiculeRegenBonus = clamp(magiculeRegenBonus, 0, 100);
        masteredRegenMultiplier = clamp(masteredRegenMultiplier, 1, 100);
        pressureStartRadius = clamp(pressureStartRadius, 1, 64);
        pressureMaxRadius = clamp(pressureMaxRadius, pressureStartRadius, 64);
        pressureGrowSeconds = clamp(pressureGrowSeconds, 0.5, 600);
        pressureStopSeconds = clamp(pressureStopSeconds, 0.5, 600);
        pressureCostPercentStart = clamp(pressureCostPercentStart, 0, 100);
        pressureCostPercentFull = clamp(pressureCostPercentFull, 0, 100);
        pressureCostMinimumStart = clamp(pressureCostMinimumStart, 0, 1e9);
        pressureCostMinimumFull = clamp(pressureCostMinimumFull, 0, 1e9);
        pressureCooldownSeconds = clamp(pressureCooldownSeconds, 0, 3600);
        pressureCooldownSecondsMastered = clamp(pressureCooldownSecondsMastered, 0, 3600);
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

    /** What a second of it costs by then, for someone with this much aura at most. */
    public double costAfter(int heldTicks, double maxAura) {
        double grown = Math.min(1.0, heldTicks / (pressureGrowSeconds * 20.0));
        double percent = pressureCostPercentStart + (pressureCostPercentFull - pressureCostPercentStart) * grown;
        double least = pressureCostMinimumStart + (pressureCostMinimumFull - pressureCostMinimumStart) * grown;
        return Math.max(least, maxAura * percent / 100.0);
    }
}
