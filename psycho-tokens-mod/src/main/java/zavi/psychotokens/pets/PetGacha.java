package zavi.psychotokens.pets;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Rarity;
import net.minecraft.util.math.random.Random;
import zavi.psychotokens.Config;
import zavi.psychotokens.PsychoTokens;
import zavi.psychotokens.Tokens;

import java.util.ArrayList;
import java.util.List;

/**
 * The pet gacha: pay, and a pet comes out of a capsule at random. One pull
 * costs five tokens and ten cost fifty; a Psycho Pet Capsule (sold in the
 * shop for five tokens) pays for one pull in place of tokens.
 *
 * A pet already owned is not wasted: it counts towards a bigger pet
 * storage, rarer pets counting for more. Ten pulls at once always include
 * a Rare or better, and a long run with nothing Legendary ends in one.
 */
public final class PetGacha {
    private static final String CAPSULE_MARK = "psycho_pet_capsule";
    public static final String SHOP_ID = "psychotokens:psycho_pet_capsule";
    public static final int CAPSULE_MODEL = 8000;
    public static final int PITY = 90; // pulls without a Legendary before one is certain

    /** What one pull gave. */
    public record Pull(Pets.Pet pet, boolean isNew, int storageGain) {}

    private PetGacha() {}

    public static ItemStack capsule(int count) {
        ItemStack stack = new ItemStack(Items.SLIME_BALL, Math.max(1, Math.min(64, count)));
        NbtCompound tag = new NbtCompound();
        tag.putBoolean(CAPSULE_MARK, true);
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(tag));
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Psycho Pet Capsule").styled(s -> s.withColor(Formatting.LIGHT_PURPLE).withBold(true).withItalic(false)));
        List<Text> lore = new ArrayList<>();
        lore.add(Text.literal("There is a pet inside. Which one? Nobody knows.").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
        lore.add(Text.literal("100 pets to collect. Each capsule is one pull.").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
        lore.add(Text.literal("Right-click to open the pet gacha.").styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)));
        stack.set(DataComponentTypes.LORE, new LoreComponent(lore));
        stack.set(DataComponentTypes.CUSTOM_MODEL_DATA, new CustomModelDataComponent(CAPSULE_MODEL));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponentTypes.RARITY, Rarity.EPIC);
        return stack;
    }

    public static boolean isCapsule(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.isOf(Items.SLIME_BALL)) {
            return false;
        }
        NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
        return data != null && data.contains(CAPSULE_MARK);
    }

    public static int capsules(PlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        int total = 0;
        for (int i = 0; i < inv.size(); i++) {
            if (isCapsule(inv.getStack(i))) {
                total += inv.getStack(i).getCount();
            }
        }
        return total;
    }

    /** Whether the player can pay for some pulls: with capsules first, then tokens. */
    public static boolean canAfford(PlayerEntity player, int pulls) {
        int price = Math.max(0, PsychoTokens.config().gachaPrice);
        int withTokens = Math.max(0, pulls - capsules(player));
        return Tokens.count(player) >= withTokens * price;
    }

    /** Takes payment for some pulls. False, and nothing taken, if the player cannot afford them. */
    public static boolean pay(PlayerEntity player, int pulls) {
        if (!canAfford(player, pulls)) {
            return false;
        }
        int left = pulls;
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.size() && left > 0; i++) {
            ItemStack s = inv.getStack(i);
            if (isCapsule(s)) {
                int used = Math.min(left, s.getCount());
                s.decrement(used);
                left -= used;
            }
        }
        inv.markDirty();
        return Tokens.take(player, left * Math.max(0, PsychoTokens.config().gachaPrice));
    }

    /** Picks how rare a pull is from a roll between 0 and 1, by the chances in the settings. */
    public static Pets.Rarity rarityFor(double roll, Config c) {
        double mythic = c.petChanceMythic, legendary = mythic + c.petChanceLegendary, epic = legendary + c.petChanceEpic, rare = epic + c.petChanceRare;
        return roll < mythic ? Pets.Rarity.MYTHIC : roll < legendary ? Pets.Rarity.LEGENDARY : roll < epic ? Pets.Rarity.EPIC : roll < rare ? Pets.Rarity.RARE : Pets.Rarity.COMMON;
    }

    /**
     * Rolls some pulls for a player and gives them the pets. Payment is
     * not taken here. With ten or more, at least one is Rare or better.
     */
    public static List<Pull> roll(ServerPlayerEntity player, int pulls, Random random) {
        return roll(player, pulls, random, PsychoTokens.config());
    }

    /** The same, with the chances given (the tests pass their own). */
    public static List<Pull> roll(ServerPlayerEntity player, int pulls, Random random, Config c) {
        PetBag.Of bag = PetBag.of(player);
        List<Pets.Rarity> rarities = new ArrayList<>();
        boolean anyGood = false;
        for (int i = 0; i < pulls; i++) {
            Pets.Rarity r = rarityFor(random.nextDouble(), c);
            bag.sinceBest++;
            if (bag.sinceBest >= PITY && r.stars < Pets.Rarity.LEGENDARY.stars) {
                r = Pets.Rarity.LEGENDARY;
            }
            if (r.stars >= Pets.Rarity.LEGENDARY.stars) {
                bag.sinceBest = 0;
            }
            anyGood = anyGood || r != Pets.Rarity.COMMON;
            rarities.add(r);
        }
        if (pulls >= 10 && !anyGood) {
            rarities.set(random.nextInt(pulls), Pets.Rarity.RARE);
        }
        List<Pull> out = new ArrayList<>();
        for (Pets.Rarity r : rarities) {
            List<Pets.Pet> pool = Pets.ofRarity(r);
            out.add(give(bag, pool.get(random.nextInt(pool.size()))));
        }
        if (bag.active.isEmpty() && !out.isEmpty()) {
            bag.active = out.get(0).pet().id(); // the first pet ever pulled comes straight out
        }
        PetBag.changed(player);
        return out;
    }

    /** Adds a pet to a bag: new, or a duplicate that counts towards storage. */
    public static Pull give(PetBag.Of bag, Pets.Pet pet) {
        int had = bag.owned.merge(pet.id(), 1, Integer::sum) - 1;
        if (had == 0) {
            return new Pull(pet, true, 0);
        }
        bag.addProgress(pet.rarity().duplicateWorth);
        return new Pull(pet, false, pet.rarity().duplicateWorth);
    }

    /** One line of chat about a pull, for players without the mod's screen and for the log. */
    public static Text describe(Pull pull) {
        Pets.Pet pet = pull.pet();
        return Text.literal(pet.rarity().starString() + " ").formatted(pet.rarity().colour)
                .append(Text.literal(pet.name()).formatted(pet.rarity().colour, Formatting.BOLD))
                .append(Text.literal(" (" + pet.rarity().title + ")" + (pull.isNew() ? " NEW!" : " again: storage +" + pull.storageGain())).formatted(Formatting.GRAY));
    }
}
