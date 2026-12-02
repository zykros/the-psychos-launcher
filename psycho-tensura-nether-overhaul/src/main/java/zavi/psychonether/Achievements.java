package zavi.psychonether;

import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The demonite achievements. Once a second each player's inventory is
 * looked through; what they have newly earned is granted (it then shows
 * as the game's own achievement, with its pop-up and its line in chat),
 * and a calm voice announces it to that player alone, in Japanese, in the
 * manner of the notices the story's world gives its people, with what it
 * said shown above the hotbar.
 *
 * The achievements themselves are files (written by make_assets.py) that
 * nothing in the game can complete by itself; only this class grants
 * them, which is how it knows the moment to speak.
 */
public final class Achievements {
    /** Every achievement, in the order they are announced when several come at once. */
    public static final List<String> ALL = List.of("demonite", "tool", "sword", "armour", "full_set", "everything");

    private Achievements() {}

    /** Which achievements somebody holding these things has earned. */
    public static List<String> earned(Iterable<ItemStack> held) {
        Set<Item> have = new HashSet<>();
        for (ItemStack stack : held) {
            if (!stack.isEmpty()) {
                have.add(stack.getItem());
            }
        }
        List<Item> tools = List.of(Gear.SWORD, Gear.PICKAXE, Gear.AXE, Gear.SHOVEL, Gear.HOE), armour = List.of(Gear.HELMET, Gear.CHESTPLATE, Gear.LEGGINGS, Gear.BOOTS);
        List<String> out = new ArrayList<>();
        boolean anyGear = Gear.ALL.stream().anyMatch(have::contains);
        if (have.contains(PsychoNether.DEMONITE) || have.contains(PsychoNether.DEMONITE_ORE.asItem()) || anyGear) {
            out.add("demonite");
        }
        if (tools.stream().anyMatch(have::contains)) {
            out.add("tool");
        }
        if (have.contains(Gear.SWORD)) {
            out.add("sword");
        }
        if (armour.stream().anyMatch(have::contains)) {
            out.add("armour");
        }
        if (have.containsAll(armour)) {
            out.add("full_set");
        }
        if (have.containsAll(Gear.ALL)) {
            out.add("everything");
        }
        return out;
    }

    public static void tick(MinecraftServer server) {
        if (server.getTicks() % 20 != 0) {
            return;
        }
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            check(player);
        }
    }

    /** Grants what a player has newly earned and announces it; returns what was new. */
    public static List<String> check(ServerPlayerEntity player) {
        List<ItemStack> held = new ArrayList<>();
        for (int i = 0; i < player.getInventory().size(); i++) {
            held.add(player.getInventory().getStack(i));
        }
        List<String> fresh = new ArrayList<>();
        for (String name : earned(held)) {
            AdvancementEntry entry = player.getServer().getAdvancementLoader().get(PsychoNether.id("demonite/" + name));
            if (entry != null && player.getAdvancementTracker().grantCriterion(entry, "earned")) {
                fresh.add(name);
            }
        }
        if (!fresh.isEmpty()) {
            announce(player, fresh.get(fresh.size() - 1));   // the greatest of them, if several came at once
        }
        return fresh;
    }

    private static void announce(ServerPlayerEntity player, String name) {
        SoundEvent voice = Sounds.person("world_voice", name);
        if (voice != null) {
            player.playSoundToPlayer(voice, SoundCategory.VOICE, 1.6f, 1f);
        }
        player.sendMessage(Text.translatable("subtitles." + PsychoNether.ID + ".voice.world_voice." + name + ".said").formatted(Formatting.AQUA), true);
    }
}
