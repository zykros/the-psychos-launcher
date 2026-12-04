package zavi.livingworld;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The mod's settings, in config/living_world.json. */
public class Settings {
    /** Whether the heads of the nations can be killed for good. Off: one brought to the brink withdraws, and remembers. */
    public boolean leadersCanDie = false;
    /** Game days before a war camp whose chief was slain (its drum still standing) raises a new chief. 0: never. */
    public int campReturnDays = 20;
    /** The most raiders a war camp keeps about its drum. */
    public int campMostRaiders = 12;
    /** Each game day, the chance that a party of other adventurers takes a posted quest before a player does. */
    public double rivalPartyChance = 0.15;
    /** Each game day, the chance that something happens between two nations (a trade pact, an incident at a border). */
    public double worldEventChance = 0.35;
    /** Whether news of the world (a camp fallen, a pact signed) is told to everyone in chat. */
    public boolean tellNews = true;
    /** Roaming orc raiders in the wild, away from any camp (0 for none; 5 is about as common as a witch). */
    public int roamingRaiderWeight = 5;
    /** At or below this standing with a nation, its guards attack on sight. */
    public int outlawBelow = -40;
    /** Whether the Holy Empire of Solenne takes a player of an undead or daemon race for an outlaw from the first (its paladins attack on sight). */
    public boolean churchHuntsUnholy = true;
    /** Whether roads are laid between the nations' places, and travelled. */
    public boolean roads = true;
    /** How far apart, in blocks, two places may be and still be joined by a road. */
    public int roadReach = 2400;
    /** How many roads a place builds to its nearest neighbours. */
    public int roadsPerPlace = 3;
    /** Whether roads have a lamp every 64 blocks. */
    public boolean roadLamps = true;
    /** The most parties (caravans, patrols, pilgrims, adventurers) on all the roads at once; 0 for none. */
    public int mostTravellers = 12;
    /** Each minute, the chance that a caravan or pilgrims on a road passing a war camp are waylaid (a tenth of it on other roads). */
    public double ambushChance = 0.1;
    /** Whether nations go to war: armies on the roads, sieges, places changing hands, refugees. */
    public boolean wars = true;
    /** Whether the legends are in the world at all, and how many days one stays away after being bested (0: for ever). */
    public boolean legends = true;
    public int legendsReturnDays = 10;
    /** Monster territories: whether there are any, the share of the world's cells that hold one, the days a pack takes to grow a stage, and the days an empty ground waits for a new leader. */
    public boolean territories = true;
    /** The Labyrinth: the game days a floor must stand empty before it is built afresh (0: never), and whether a player who would die down there is thrown out alive instead. */
    public int labyrinthResetDays = 3;
    public boolean labyrinthSparesLives = true;
    /** Beside Tensura: a villain of the Labyrinth rises to meet a challenger whose EP is greater than its own (up to three times as hard to hurt and as hard-hitting). Its floor's depth is always the least it is. */
    public boolean villainsMatchChallengers = true;
    /** How many of the wild creatures of 1.8.0 appear: 1 is as many as the mod means, 0.5 half as many, 0 none at all. */
    public double wildCreatures = 1.0;
    /** How far from where the world began (in blocks) the middling wild creatures start to appear, and the strong ones. Weak ones appear anywhere. */
    public int wildMidFrom = 300;
    public int wildStrongFrom = 800;
    public double territoryChance = 0.4;
    public int territoryGrowDays = 8;
    public int territoryReturnDays = 6;
    /** Two nations whose standing with one another sinks to this go to war (-100 to -40). */
    public int warBelow = -70;
    /** Each game day, the chance that two nations already hostile to one another fall out further. Raise it for more wars; 0 leaves it to chance events. */
    public double warTension = 0.15;
    /** Game days before two nations at war are weary enough to make a truce. */
    public int warDays = 12;
    /** Game days an army will sit before a place it cannot take, before it goes home. */
    public int siegeDays = 3;
    /** Whether a place whose garrison is beaten is taken by the victor. Off: it is plundered and left to its own nation. */
    public boolean placesChangeHands = true;
    /** Below this standing, a nation's shopkeepers will not serve. */
    public int noTradeBelow = -15;
    /** Guild points needed for each rank after F: E, D, C, B, A, Special A, S, Special S. */
    public int[] rankPoints = {10, 30, 70, 150, 300, 600, 1200, 2500};
    /** The strongest foe a member must have slain for each of those ranks, in Tensura's EP (without Tensura: its health times 100). */
    public double[] rankFoe = {0, 1000, 3000, 6000, 10000, 100000, 400000, 1000000};
    /** Creatures of other mods that town guards must never attack (Tensura's own peaceful folk). */
    public List<String> guardsSpare = new ArrayList<>(List.of("tensura:goblin", "tensura:dwarf", "tensura:lizardman", "tensura:slime", "tensura:metal_slime", "tensura:orc",
            "tensura:direwolf", "tensura:hound_dog", "tensura:pegasus", "tensura:unicorn", "tensura:winged_cat"));

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("living_world.json");
    }

    public static Settings load() {
        Path p = path();
        try {
            Settings s = Files.exists(p) ? GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), Settings.class) : null;
            Settings usual = new Settings();
            if (s == null) {
                s = usual;
            }
            if (s.rankPoints == null || s.rankPoints.length != 8) {
                s.rankPoints = usual.rankPoints;
            }
            if (s.rankFoe == null || s.rankFoe.length != 8) {
                s.rankFoe = usual.rankFoe;
            }
            if (s.guardsSpare == null) {
                s.guardsSpare = usual.guardsSpare;
            }
            s.campMostRaiders = Math.max(3, Math.min(40, s.campMostRaiders));
            s.rivalPartyChance = Math.max(0, Math.min(1, s.rivalPartyChance));
            s.worldEventChance = Math.max(0, Math.min(1, s.worldEventChance));
            s.roadReach = Math.max(300, Math.min(6000, s.roadReach));
            s.roadsPerPlace = Math.max(0, Math.min(6, s.roadsPerPlace));
            s.mostTravellers = Math.max(0, Math.min(64, s.mostTravellers));
            s.ambushChance = Math.max(0, Math.min(1, s.ambushChance));
            s.warBelow = Math.max(-100, Math.min(-40, s.warBelow));
            s.warTension = Math.max(0, Math.min(1, s.warTension));
            s.warDays = Math.max(1, Math.min(200, s.warDays));
            s.siegeDays = Math.max(1, Math.min(50, s.siegeDays));
            s.legendsReturnDays = Math.max(0, Math.min(1000, s.legendsReturnDays));
            s.territoryChance = Math.max(0, Math.min(1, s.territoryChance));
            s.labyrinthResetDays = Math.max(0, Math.min(1000, s.labyrinthResetDays));
            s.territoryGrowDays = Math.max(0, Math.min(1000, s.territoryGrowDays));
            s.territoryReturnDays = Math.max(1, Math.min(1000, s.territoryReturnDays));
            Files.createDirectories(p.getParent());
            Files.writeString(p, GSON.toJson(s), StandardCharsets.UTF_8);
            return s;
        } catch (java.io.IOException | RuntimeException e) {
            LivingWorld.LOG.error("Could not read {} ({}); using the usual settings", p, e.toString());
            return new Settings();
        }
    }
}
