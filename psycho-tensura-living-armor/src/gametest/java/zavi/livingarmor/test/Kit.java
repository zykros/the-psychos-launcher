package zavi.livingarmor.test;

import io.github.manasmods.manascore.race.api.ManasRaceInstance;
import io.github.manasmods.manascore.race.api.RaceAPI;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Stage;
import zavi.livingarmor.race.Races;

import java.util.UUID;

/** What the tests share: stand-in players, suits of armor, and a way to say what went wrong. */
final class Kit {
    private Kit() {}

    static void check(boolean ok, String what) {
        if (!ok) {
            throw new GameTestAssertException(what);
        }
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1.0e-3 * Math.max(1, Math.abs(b));
    }

    /** A stand-in player at a spot of the test's own plot. It is not ticked, is not in the server's player list and cannot be hurt. */
    static ServerPlayer player(GameTestHelper ctx, String name, int id, int x, int z) {
        ServerPlayer p = FakePlayer.get(ctx.getLevel(), new com.mojang.authlib.GameProfile(new UUID(0x5a5a, id), name));
        Vec3 at = Vec3.atBottomCenterOf(ctx.absolutePos(new BlockPos(x, 2, z)));
        p.setPos(at.x, at.y, at.z);
        p.getInventory().clearContent();
        p.setHealth(p.getMaxHealth());
        return p;
    }

    static ServerPlayer armor(GameTestHelper ctx, String name, int id, int x, int z, Stage stage) {
        ServerPlayer p = player(ctx, name, id, x, z);
        become(p, stage);
        return p;
    }

    static void become(ServerPlayer p, Stage stage) {
        check(RaceAPI.getRaceFrom(p).setRace(Races.of(stage), false), "could not make the test player a " + stage.id);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            put(p, slot, ItemStack.EMPTY);
        }
        p.getInventory().clearContent();
        raceOf(p).setTag(null);
        p.setHealth(p.getMaxHealth());
    }

    static ManasRaceInstance raceOf(ServerPlayer p) {
        return RaceAPI.getRaceFrom(p).getRace().orElseThrow();
    }

    static void energy(ServerPlayer p, double aura, double magicule) {
        EnergyHelper.setMaxAura(p, aura);
        EnergyHelper.setMaxMagicule(p, magicule);
        var e = io.github.manasmods.tensura.storage.TensuraStorages.getExistenceFrom(p);
        e.setAura(aura);
        e.setMagicule(magicule);
    }

    static final Item[] IRON = {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS};
    static final Item[] DIAMOND = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};
    static final Item[] NETHERITE = {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS};
    static final Item[] LEATHER = {Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS};

    static void wear(ServerPlayer p, Item[] suit) {
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            put(p, slots[i], suit[i] == null ? ItemStack.EMPTY : new ItemStack(suit[i]));
        }
    }

    /** Puts a thing on, and does what the game's own tick would for a real player: the thing's attributes come with it. */
    static void put(ServerPlayer p, EquipmentSlot slot, ItemStack stack) {
        p.getItemBySlot(slot).forEachModifier(slot, (attribute, modifier) -> {
            var has = p.getAttributes().getInstance(attribute);
            if (has != null) {
                has.removeModifier(modifier);
            }
        });
        p.setItemSlot(slot, stack);
        stack.forEachModifier(slot, (attribute, modifier) -> {
            var has = p.getAttributes().getInstance(attribute);
            if (has != null) {
                has.removeModifier(modifier.id());
                has.addTransientModifier(modifier);
            }
        });
    }
}
