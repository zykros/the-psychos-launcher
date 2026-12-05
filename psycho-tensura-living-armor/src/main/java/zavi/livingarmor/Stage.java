package zavi.livingarmor;

import java.util.List;

/**
 * The stages of the race, in order. The first five are the ordinary
 * evolutions; the last two are what a Sovereign Armor becomes when it
 * awakens as a True Demon Lord or as a True Hero.
 */
public enum Stage {
    LIVING("living_armor"),
    ENCHANTED("enchanted_armor"),
    DREAD("dread_armor"),
    LORD("arcane_armor_lord"),
    SOVEREIGN("sovereign_armor"),
    ABYSSAL("abyssal_armor_sovereign"),
    CELESTIAL("celestial_armor_sovereign");

    public final String id;

    Stage(String id) {
        this.id = id;
    }

    /** How far along: 0 for the first stage, 4 for the Sovereign, 5 for either awakened one. */
    public int tier() {
        return Math.min(ordinal(), 5);
    }

    public boolean atLeast(Stage other) {
        return tier() >= other.tier();
    }

    public boolean awakened() {
        return this == ABYSSAL || this == CELESTIAL;
    }

    public Config.StageNumbers numbers() {
        return Config.get().stages.get(id);
    }

    public static final List<Stage> ALL = List.of(values());

    public static Stage byId(String id) {
        for (Stage stage : ALL) {
            if (stage.id.equals(id)) {
                return stage;
            }
        }
        return null;
    }
}
