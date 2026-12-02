package zavi.psychonether;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** The mod's few settings, in config/psycho_nether.json. */
public class Settings {
    /** Demons grow when a player stronger than they are (by Tensura EP) comes to fight them. */
    public boolean growWithPower = true;
    /** For every doubling of the player's EP past the demon's own, the demon gains this share of its health... */
    public double healthPerDoubling = 0.5;
    /** ...and hits this share harder. */
    public double damagePerDoubling = 0.25;
    /** The most times its ordinary health or damage a demon can reach. */
    public double most = 8;
    /** Mini bosses and bosses weigh on players far weaker than they are (slowness, weakness, darkness). */
    public boolean fearAura = true;
    /** Demonite gear grows with its wearer's EP (beside Tensura only). */
    public boolean gearScaling = true;
    /** Demonite gear draws magicules from its wearer, and goes dormant without them (beside Tensura only). */
    public boolean gearDrain = true;
    /** Magicules a second for each piece of demonite armour worn, and for a demonite tool held. More as the gear grows. */
    public double gearDrainPerPiece = 3, gearDrainHeld = 2;
    /** Magicules for each blow struck, and each block mined, with a demonite tool. */
    public double gearDrainPerHit = 20, gearDrainPerBlock = 5;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("psycho_nether.json");
    }

    public static Settings load() {
        Path p = path();
        try {
            Settings s = Files.exists(p) ? GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), Settings.class) : null;
            if (s == null) {
                s = new Settings();
            }
            s.healthPerDoubling = Math.max(0, Math.min(100, s.healthPerDoubling));
            s.damagePerDoubling = Math.max(0, Math.min(100, s.damagePerDoubling));
            s.most = Math.max(1, Math.min(1000, s.most));
            Files.createDirectories(p.getParent());
            Files.writeString(p, GSON.toJson(s), StandardCharsets.UTF_8);
            return s;
        } catch (java.io.IOException | RuntimeException e) {
            PsychoNether.LOG.error("Could not read {} ({}); using the usual settings", p, e.toString());
            return new Settings();
        }
    }

    /** How many times its ordinary health and damage a demon gets against a player of this EP. */
    public record Factors(double health, double damage) {}

    public static Factors factors(double playerEP, double ownEP, double healthPerDoubling, double damagePerDoubling, double most) {
        if (playerEP <= 0 || ownEP <= 0 || playerEP <= ownEP) {
            return new Factors(1, 1);
        }
        double doublings = Math.log(playerEP / ownEP) / Math.log(2);
        double cap = Math.max(1, most);
        return new Factors(Math.min(cap, 1 + Math.max(0, healthPerDoubling) * doublings), Math.min(cap, 1 + Math.max(0, damagePerDoubling) * doublings));
    }
}
