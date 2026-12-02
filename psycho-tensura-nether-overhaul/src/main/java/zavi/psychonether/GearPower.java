package zavi.psychonether;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.Item;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Demonite gear is alive with its wearer's power, and feeds on it.
 *
 * It grows: the more Tensura EP its wearer has, the harder a demonite
 * weapon hits and the more demonite armour protects (a fifth more for
 * every doubling of EP past 50,000, up to twice as much).
 *
 * It drinks: every second each piece worn, and a tool held, draws
 * magicules from its wearer; every blow struck and every block mined
 * with it draws more. With no magicules left to give, the gear goes
 * dormant, and is worth half of what it ordinarily is, until there are
 * magicules again.
 *
 * Without Tensura there is neither EP nor magicules, and it does neither.
 */
public final class GearPower {
    static final Identifier DAMAGE = PsychoNether.id("demonite_power_damage"), ARMOUR = PsychoNether.id("demonite_power_armour"),
            TOUGHNESS = PsychoNether.id("demonite_power_toughness");
    /** Where growing starts, and the most the gear can grow to. */
    public static final double START_EP = 50_000, MOST = 2.0, DORMANT = 0.5;
    private static final Set<UUID> dormant = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Double> told = new ConcurrentHashMap<>();

    private GearPower() {}

    /** How many times its ordinary strength demonite gear is for a wearer of this EP. */
    public static double factor(double ep) {
        if (ep <= START_EP) {
            return 1;
        }
        return Math.min(MOST, 1 + 0.2 * Math.log(ep / START_EP) / Math.log(2));
    }

    /** What a second of wearing and holding costs, in magicules: so much a piece worn and so much for a tool in hand, more as the gear grows. */
    public static double upkeep(int worn, boolean holding, double factor, Settings s) {
        return (worn * s.gearDrainPerPiece + (holding ? s.gearDrainHeld : 0)) * factor;
    }

    public static void register() {
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (player instanceof ServerPlayerEntity sp && isGear(sp.getMainHandStack().getItem())) {
                spend(sp, PsychoNether.settings().gearDrainPerHit);
            }
            return ActionResult.PASS;
        });
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (player instanceof ServerPlayerEntity sp && isGear(sp.getMainHandStack().getItem())) {
                spend(sp, PsychoNether.settings().gearDrainPerBlock);
            }
        });
    }

    static boolean isGear(Item item) {
        return Gear.ALL.contains(item);
    }

    /** Takes magicules from a player; if they had not enough, their gear goes dormant. */
    private static void spend(ServerPlayerEntity player, double amount) {
        if (Tensura.present() && amount > 0 && PsychoNether.settings().gearDrain && !player.isCreative() && !Tensura.drain(player, amount)) {
            dormant.add(player.getUuid());
        }
    }

    public static void tick(MinecraftServer server) {
        if (server.getTicks() % 20 != 0) {
            return;
        }
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            second(player);
        }
    }

    private static void second(ServerPlayerEntity player) {
        Settings s = PsychoNether.settings();
        int worn = 0;
        double armour = 0, toughness = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            if (player.getEquippedStack(slot).getItem() instanceof ArmorItem piece && isGear(piece)) {
                worn++;
                armour += piece.getProtection();
                toughness += piece.getToughness();
            }
        }
        boolean holding = isGear(player.getMainHandStack().getItem());
        double factor = 1;
        if (Tensura.present() && s.gearScaling && (worn > 0 || holding)) {
            factor = factor(Tensura.ep(player));
            boolean fed = !s.gearDrain || player.isCreative() || Tensura.drain(player, upkeep(worn, holding, factor, s));
            if (fed && Tensura.magicule(player) > 0) {
                dormant.remove(player.getUuid());
            } else if (!fed) {
                dormant.add(player.getUuid());
            }
            if (dormant.contains(player.getUuid())) {
                factor = DORMANT;
            }
            Double before = told.put(player.getUuid(), factor);
            if (before == null || Math.abs(before - factor) >= 0.1) {
                player.sendMessage(factor == DORMANT
                        ? Text.literal("Your demonite gear is starved of magicules and has gone dormant.").formatted(Formatting.DARK_RED)
                        : Text.literal("Your demonite gear stirs with your power: ×" + Math.round(factor * 10) / 10.0 + ".").formatted(Formatting.RED), true);
            }
        } else {
            told.remove(player.getUuid());
            dormant.remove(player.getUuid());
        }
        set(player, EntityAttributes.GENERIC_ATTACK_DAMAGE, DAMAGE, holding ? (factor - 1) * Gear.tool(Tensura.present())[2] : 0);
        set(player, EntityAttributes.GENERIC_ARMOR, ARMOUR, (factor - 1) * armour);
        set(player, EntityAttributes.GENERIC_ARMOR_TOUGHNESS, TOUGHNESS, (factor - 1) * toughness);
    }

    private static void set(ServerPlayerEntity player, RegistryEntry<EntityAttribute> attribute, Identifier id, double amount) {
        EntityAttributeInstance instance = player.getAttributeInstance(attribute);
        if (instance == null) {
            return;
        }
        EntityAttributeModifier have = instance.getModifier(id);
        if (have != null && Math.abs(have.value() - amount) < 0.001) {
            return;
        }
        instance.removeModifier(id);
        if (Math.abs(amount) > 0.001) {
            instance.addTemporaryModifier(new EntityAttributeModifier(id, amount, EntityAttributeModifier.Operation.ADD_VALUE));
        }
    }

    public static void clear(MinecraftServer server) {
        dormant.clear();
        told.clear();
    }
}
