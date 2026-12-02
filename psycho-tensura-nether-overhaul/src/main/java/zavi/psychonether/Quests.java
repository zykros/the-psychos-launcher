package zavi.psychonether;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.PersistentState;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The capital's bounties. A player reads the quest board in the plaza to
 * take the next one, hunts what it names, and comes back to the board for
 * the reward. They run in order, from culling imps to slaying the Abyss
 * Dragon; after the last, the hunt for greater demons can be taken again
 * and again. Each player's place is kept with the world.
 */
public final class Quests {
    public record Quest(String title, String task, Predicate<Entity> counts, int need, Supplier<List<ItemStack>> reward) {}

    private static Predicate<Entity> rank(Rank... ranks) {
        return e -> {
            if (e instanceof DemonEntity d) {
                for (Rank r : ranks) {
                    if (d.rank == r) {
                        return true;
                    }
                }
            }
            return false;
        };
    }

    private static ItemStack horns(int n) {
        return new ItemStack(PsychoNether.DEMON_HORN, n);
    }

    private static ItemStack t(String id, int n, ItemStack fallback) {
        return Goods.tensura(id, n, fallback);
    }

    // The rewards are Tensura's own (potions, magic crystals, its metals up to hihi'irokane, daemon and dragon essence);
    // the ordinary thing after each is what is paid on a server without Tensura.
    public static final List<Quest> ALL = List.of(
            new Quest("Pest Control", "Cull 10 Imps", rank(Rank.IMP), 10,
                    () -> List.of(horns(8), t("low_potion", 4, new ItemStack(Items.GOLD_INGOT, 6)))),
            new Quest("Things in the Dark", "Banish 6 Shades", rank(Rank.SHADE), 6,
                    () -> List.of(horns(12), t("low_quality_magic_crystal", 4, new ItemStack(Items.ENDER_PEARL, 4)))),
            new Quest("The Jesters' Court", "Slay 10 Lesser Demons", rank(Rank.LESSER), 10,
                    () -> List.of(horns(16), t("low_magisteel_ingot", 6, new ItemStack(Items.DIAMOND, 4)), t("high_potion", 2, new ItemStack(Items.GOLDEN_APPLE, 1)))),
            new Quest("Big Game", "Slay 5 Greater Demons", rank(Rank.GREATER), 5,
                    () -> List.of(horns(20), t("high_magisteel_ingot", 4, new ItemStack(Items.NETHERITE_SCRAP, 2)), t("medium_quality_magic_crystal", 2, new ItemStack(Items.DIAMOND, 2)))),
            new Quest("The Tower's Master", "Slay an Arch Demon", rank(Rank.ARCH), 1,
                    () -> List.of(new ItemStack(PsychoNether.DEMON_CORE), t("mithril_ingot", 4, new ItemStack(Items.DIAMOND, 8)), t("daemon_essence", 1, new ItemStack(Items.EXPERIENCE_BOTTLE, 16)))),
            new Quest("The Altar's Keeper", "Slay an Abyss Knight", rank(Rank.KNIGHT), 1,
                    () -> List.of(new ItemStack(Items.TOTEM_OF_UNDYING), t("pure_magisteel_ingot", 3, new ItemStack(Items.NETHERITE_INGOT, 1)), t("full_potion", 1, new ItemStack(Items.GOLDEN_APPLE, 2)))),
            new Quest("A Colour Falls", "Defeat any Primordial", rank(Rank.COLOURS), 1,
                    () -> List.of(t("adamantite_ingot", 4, new ItemStack(Items.NETHERITE_INGOT, 3)), t("high_quality_magic_crystal", 2, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 2)), t("daemon_essence", 2, new ItemStack(Items.DIAMOND, 8)))),
            new Quest("The Lord of the Nether", "Defeat the Abyssal Primordial", rank(Rank.PRIMORDIAL), 1,
                    () -> List.of(t("hihiirokane_ingot", 4, new ItemStack(Items.NETHERITE_BLOCK, 1)), t("full_potion", 3, new ItemStack(Items.NETHER_STAR, 1)), t("daemon_essence", 4, new ItemStack(Items.DIAMOND_BLOCK, 2)))),
            new Quest("Dragonslayer", "Slay the Abyss Dragon", e -> e instanceof DragonEntity, 1,
                    () -> List.of(t("hihiirokane_ingot", 8, new ItemStack(Items.NETHERITE_BLOCK, 2)), t("dragon_essence", 2, new ItemStack(Items.NETHER_STAR, 2)), horns(64))),
            new Quest("The Long Hunt", "Slay 8 Greater Demons (can be taken again)", rank(Rank.GREATER), 8,
                    () -> List.of(horns(24), t("high_magisteel_ingot", 2, new ItemStack(Items.DIAMOND, 4)), t("high_potion", 2, new ItemStack(Items.GOLDEN_APPLE, 1)))));

    private Quests() {}

    /** Where each player is: which quest (an index into ALL), how far along, and whether they have taken it yet. */
    public static class Book extends PersistentState {
        final Map<UUID, int[]> places = new HashMap<>();   // {quest, progress, taken}

        static final Type<Book> TYPE = new Type<>(Book::new, Book::read, null);

        static Book read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
            Book book = new Book();
            for (String key : nbt.getKeys()) {
                int[] place = nbt.getIntArray(key);
                if (place.length == 3) {
                    try {
                        book.places.put(UUID.fromString(key), place);
                    } catch (IllegalArgumentException ignored) {
                        // not a player's entry
                    }
                }
            }
            return book;
        }

        @Override
        public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
            places.forEach((id, place) -> nbt.putIntArray(id.toString(), place));
            return nbt;
        }
    }

    private static Book book(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(Book.TYPE, "psycho_nether_quests");
    }

    private static int[] place(Book book, UUID player) {
        return book.places.computeIfAbsent(player, id -> new int[]{0, 0, 0});
    }

    /** For the tests and for anyone curious: {quest, progress, taken}. */
    public static int[] where(ServerPlayerEntity player) {
        return place(book(player.getServer()), player.getUuid()).clone();
    }

    /** A player reads the board: takes the next quest, hears how the current one stands, or is paid for a finished one. */
    public static void read(ServerPlayerEntity player) {
        Book book = book(player.getServer());
        int[] place = place(book, player.getUuid());
        Quest quest = ALL.get(Math.min(place[0], ALL.size() - 1));
        if (place[2] == 0) {
            place[2] = 1;
            place[1] = 0;
            player.sendMessage(Text.literal("✦ Bounty taken: " + quest.title).formatted(Formatting.GOLD, Formatting.BOLD), false);
            player.sendMessage(Text.literal("  " + quest.task + ". Come back to a quest board when it is done.").formatted(Formatting.YELLOW), false);
            player.getWorld().playSound(null, player.getBlockPos(), Sounds.effect("quest_take") != null ? Sounds.effect("quest_take") : SoundEvents.ITEM_BOOK_PAGE_TURN, SoundCategory.PLAYERS, 1f, 1f);
        } else if (place[1] < quest.need) {
            player.sendMessage(Text.literal("Bounty: " + quest.title + " (" + quest.task + "): " + place[1] + " of " + quest.need + ".").formatted(Formatting.YELLOW), false);
        } else {
            for (ItemStack stack : quest.reward.get()) {
                player.getInventory().offerOrDrop(stack);
            }
            player.addExperience(50 + place[0] * 50);
            player.sendMessage(Text.literal("✦ Bounty paid: " + quest.title + "!").formatted(Formatting.GREEN, Formatting.BOLD), false);
            player.getWorld().playSound(null, player.getBlockPos(), Sounds.effect("quest_done") != null ? Sounds.effect("quest_done") : SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 1f, 1f);
            if (place[0] < ALL.size() - 1) {
                place[0]++;
                player.sendMessage(Text.literal("  Read the board again for the next one: " + ALL.get(place[0]).title + ".").formatted(Formatting.YELLOW), false);
            } else {
                player.sendMessage(Text.literal("  The Long Hunt can be taken again whenever you like.").formatted(Formatting.YELLOW), false);
            }
            place[1] = 0;
            place[2] = 0;
        }
        book.markDirty();
    }

    /** Something died: if a player with a bounty on its kind is to thank, it counts. */
    public static void onDeath(LivingEntity dead, DamageSource source) {
        ServerPlayerEntity killer = source.getAttacker() instanceof ServerPlayerEntity p ? p
                : dead.getPrimeAdversary() instanceof ServerPlayerEntity p ? p : null;
        if (killer != null) {
            count(killer, dead);
        }
    }

    /** Counts a kill towards a player's bounty; true if it counted. */
    public static boolean count(ServerPlayerEntity killer, Entity dead) {
        Book book = book(killer.getServer());
        int[] place = place(book, killer.getUuid());
        Quest quest = ALL.get(Math.min(place[0], ALL.size() - 1));
        if (place[2] == 0 || place[1] >= quest.need || !quest.counts.test(dead)) {
            return false;
        }
        place[1]++;
        book.markDirty();
        killer.sendMessage(Text.literal("Bounty: " + quest.task + " " + place[1] + "/" + quest.need
                + (place[1] >= quest.need ? " — done! Return to a quest board." : "")).formatted(place[1] >= quest.need ? Formatting.GREEN : Formatting.YELLOW), true);
        return true;
    }
}
