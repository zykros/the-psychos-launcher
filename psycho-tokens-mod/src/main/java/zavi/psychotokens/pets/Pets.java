package zavi.psychotokens.pets;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The hundred Psycho Pets: who they are. The list is made by
 * tools/make_pets.py (from tools/pets_roster.py) and read here from
 * data/psychotokens/pets.json inside the jar, so the server and each
 * player's game agree on it.
 */
public final class Pets {
    public enum Rarity {
        COMMON("Common", Formatting.WHITE, 1, 1, 0.40f),
        RARE("Rare", Formatting.AQUA, 2, 2, 0.44f),
        EPIC("Epic", Formatting.LIGHT_PURPLE, 3, 4, 0.48f),
        LEGENDARY("Legendary", Formatting.GOLD, 4, 8, 0.58f),
        MYTHIC("Mythic", Formatting.RED, 5, 16, 0.56f);

        public final String title;
        public final Formatting colour;
        public final int stars;
        /** How much a duplicate of one of these adds towards a bigger storage. */
        public final int duplicateWorth;
        /** How big the pet stands in the world, in blocks: tiny, about half a block or less. */
        public final float size;

        Rarity(String title, Formatting colour, int stars, int duplicateWorth, float size) {
            this.title = title;
            this.colour = colour;
            this.stars = stars;
            this.duplicateWorth = duplicateWorth;
            this.size = size;
        }

        public String starString() {
            return "★".repeat(stars);
        }
    }

    public record Pet(String id, String name, Rarity rarity, String moves, String voice, int model) {
        public boolean floats() {
            return moves.equals("float") || moves.equals("flutter");
        }

        /** The pet as an item: how it is shown in the world, and in windows. (A game without the mod sees a slime ball.) */
        public ItemStack icon(int state) {
            ItemStack stack = new ItemStack(Items.SLIME_BALL);
            NbtCompound tag = new NbtCompound();
            tag.putString(MARK, id);
            tag.putInt(STATE, state);
            stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(tag));
            stack.set(DataComponentTypes.CUSTOM_MODEL_DATA, new CustomModelDataComponent(model));
            stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal(name).styled(s -> s.withColor(rarity.colour).withBold(true).withItalic(false)));
            return stack;
        }
    }

    /** The hidden marks on a pet's item: which pet it is, and what it is doing (so a player's game can animate it). */
    public static final String MARK = "psycho_pet", STATE = "psycho_pet_state";
    // What a pet is doing.
    public static final int IDLE = 0, MOVING = 1, HAPPY = 2, ALERT = 3, ASLEEP = 4;

    private static final List<Pet> ALL = new ArrayList<>();
    private static final Map<String, Pet> BY_ID = new LinkedHashMap<>();

    private Pets() {}

    private record Entry(String id, String name, String rarity, String moves, String voice, int model) {}

    static {
        try (var in = Pets.class.getResourceAsStream("/data/psychotokens/pets.json")) {
            List<Entry> entries = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), new TypeToken<List<Entry>>() {}.getType());
            for (Entry e : entries) {
                Pet pet = new Pet(e.id, e.name, Rarity.valueOf(e.rarity.toUpperCase(java.util.Locale.ROOT)), e.moves, e.voice, e.model);
                ALL.add(pet);
                BY_ID.put(pet.id, pet);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Psycho Tokens could not read its list of pets", e);
        }
    }

    public static List<Pet> all() {
        return ALL;
    }

    public static Pet byId(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static List<Pet> ofRarity(Rarity rarity) {
        List<Pet> out = new ArrayList<>();
        for (Pet p : ALL) {
            if (p.rarity == rarity) {
                out.add(p);
            }
        }
        return out;
    }

    /** Which pet an item shows, or null if it is not a pet. */
    public static Pet of(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.isOf(Items.SLIME_BALL)) {
            return null;
        }
        NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
        return data == null || !data.contains(MARK) ? null : byId(data.copyNbt().getString(MARK));
    }

    public static int stateOf(ItemStack stack) {
        NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
        return data == null ? IDLE : data.copyNbt().getInt(STATE);
    }
}
