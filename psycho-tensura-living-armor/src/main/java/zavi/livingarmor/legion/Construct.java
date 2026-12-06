package zavi.livingarmor.legion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.UUID;

/**
 * One animated armor, as the world remembers it. This record is the
 * construct: its equipment lives here and nowhere else, and the figure
 * walking about is only its body for as long as someone is there to see
 * it (ConstructEntity, made from this and written back to it).
 */
public final class Construct {
    /** Where each piece of equipment is kept, in this order. */
    public static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

    /** In the world and serving; put away as a spirit; or worn by someone as their armor. */
    public enum Life { ACTIVE, DORMANT, ATTACHED }

    /** Where it should be. */
    public enum Move { FOLLOW, HOLD, GUARD, ASSIST, RETREAT }

    /** Whom it may fight. */
    public enum Stance { AGGRESSIVE, DEFENSIVE, PASSIVE }

    public enum Role { NONE, GUARDIAN, VANGUARD, DUELIST, MARKSMAN, SPELLBOUND, SENTINEL, COMMANDER }

    public UUID id = UUID.randomUUID();
    public UUID owner;
    public String name = "";
    public final ItemStack[] gear = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
    /** Health as last seen; under zero means "whole", for one that has never had a body. */
    public double health = -1;
    /** Its own reserve of magicules, given by its owner. */
    public double reserve;
    public Life life = Life.ACTIVE;
    public Move move = Move.FOLLOW;
    public Stance stance = Stance.AGGRESSIVE;
    public Role role = Role.NONE;
    /** The spell a Spellbound Armor was given, by name; empty for none. */
    public String spell = "";
    /** The squad it belongs to, 0 for none. */
    public int squad;
    /** Its place in a formation, kept so it does not swap about. */
    public int file;
    /** A foe its owner has set it on; whom it follows and defends in place of its owner; whom it is worn by. */
    public UUID focus, ward, wearer;
    /** Where it was last. */
    public ResourceKey<Level> dimension = Level.OVERWORLD;
    public double x, y, z;
    /** The spot it holds or guards, and how far it may patrol from it. */
    public BlockPos anchor;
    public int radius = 8;
    /** Kept in reserve: stays behind until ordered forward. */
    public boolean held;
    /** What it has done. */
    public long born, served, kills, defended;
    public double intercepted, dealt, proficiency;
    /** Game times: when it last fought, when it fell dormant, when a waking one will be awake (0: not waking), since when its reserve has been empty. */
    public long lastFight, dormantSince, wakeAt, emptySince;
    /** Until when an Armorer's imbuement steadies it. */
    public long imbuedUntil;
    /** What raising it cost, which waking and repairs are priced by. */
    public double invested;

    public boolean veteran() {
        return proficiency >= 100;
    }

    /** Its proficiency as a rank from 0 (raw) to 5. */
    public int rank() {
        double[] marks = {25, 100, 300, 800, 2000};
        int rank = 0;
        for (double mark : marks) {
            if (proficiency >= mark) {
                rank++;
            }
        }
        return rank;
    }

    public ItemStack gear(EquipmentSlot slot) {
        for (int i = 0; i < SLOTS.length; i++) {
            if (SLOTS[i] == slot) {
                return gear[i];
            }
        }
        return ItemStack.EMPTY;
    }

    public int pieces() {
        int pieces = 0;
        for (int i = 0; i < 4; i++) {
            if (!gear[i].isEmpty()) {
                pieces++;
            }
        }
        return pieces;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putUUID("owner", owner);
        tag.putString("name", name);
        ListTag items = new ListTag();
        for (int i = 0; i < gear.length; i++) {
            if (!gear[i].isEmpty()) {
                CompoundTag item = new CompoundTag();
                item.putByte("slot", (byte) i);
                item.put("item", gear[i].save(registries));
                items.add(item);
            }
        }
        tag.put("gear", items);
        tag.putDouble("health", health);
        tag.putDouble("reserve", reserve);
        tag.putString("life", life.name());
        tag.putString("move", move.name());
        tag.putString("stance", stance.name());
        tag.putString("role", role.name());
        tag.putString("spell", spell);
        tag.putInt("squad", squad);
        tag.putInt("file", file);
        if (focus != null) {
            tag.putUUID("focus", focus);
        }
        if (ward != null) {
            tag.putUUID("ward", ward);
        }
        if (wearer != null) {
            tag.putUUID("wearer", wearer);
        }
        tag.putString("dimension", dimension.location().toString());
        tag.putDouble("x", x);
        tag.putDouble("y", y);
        tag.putDouble("z", z);
        if (anchor != null) {
            tag.putLong("anchor", anchor.asLong());
        }
        tag.putInt("radius", radius);
        tag.putBoolean("held", held);
        tag.putLong("born", born);
        tag.putLong("served", served);
        tag.putLong("kills", kills);
        tag.putLong("defended", defended);
        tag.putDouble("intercepted", intercepted);
        tag.putDouble("dealt", dealt);
        tag.putDouble("proficiency", proficiency);
        tag.putLong("lastFight", lastFight);
        tag.putLong("dormantSince", dormantSince);
        tag.putLong("wakeAt", wakeAt);
        tag.putLong("emptySince", emptySince);
        tag.putLong("imbuedUntil", imbuedUntil);
        tag.putDouble("invested", invested);
        return tag;
    }

    /** Null for a record that cannot be read (no id or owner): better one lost than a save that will not load. */
    public static Construct load(CompoundTag tag, HolderLookup.Provider registries) {
        if (!tag.hasUUID("id") || !tag.hasUUID("owner")) {
            return null;
        }
        Construct c = new Construct();
        c.id = tag.getUUID("id");
        c.owner = tag.getUUID("owner");
        c.name = tag.getString("name");
        ListTag items = tag.getList("gear", Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            CompoundTag item = items.getCompound(i);
            int slot = item.getByte("slot");
            if (slot >= 0 && slot < c.gear.length) {
                // an item of a mod that has since been taken out reads as nothing, and the construct goes on without it
                c.gear[slot] = ItemStack.parse(registries, item.getCompound("item")).orElse(ItemStack.EMPTY);
            }
        }
        c.health = tag.getDouble("health");
        c.reserve = tag.getDouble("reserve");
        c.life = named(Life.values(), tag.getString("life"), Life.ACTIVE);
        c.move = named(Move.values(), tag.getString("move"), Move.FOLLOW);
        c.stance = named(Stance.values(), tag.getString("stance"), Stance.AGGRESSIVE);
        c.role = named(Role.values(), tag.getString("role"), Role.NONE);
        c.spell = tag.getString("spell");
        c.squad = tag.getInt("squad");
        c.file = tag.getInt("file");
        c.focus = tag.hasUUID("focus") ? tag.getUUID("focus") : null;
        c.ward = tag.hasUUID("ward") ? tag.getUUID("ward") : null;
        c.wearer = tag.hasUUID("wearer") ? tag.getUUID("wearer") : null;
        if (c.life == Life.ATTACHED) {
            // no wearing outlasts the server: one that was worn when it stopped is simply itself again
            c.life = Life.ACTIVE;
            c.wearer = null;
        }
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("dimension"));
        c.dimension = dimension == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, dimension);
        c.x = tag.getDouble("x");
        c.y = tag.getDouble("y");
        c.z = tag.getDouble("z");
        c.anchor = tag.contains("anchor") ? BlockPos.of(tag.getLong("anchor")) : null;
        c.radius = Math.max(2, Math.min(32, tag.getInt("radius")));
        c.held = tag.getBoolean("held");
        c.born = tag.getLong("born");
        c.served = tag.getLong("served");
        c.kills = tag.getLong("kills");
        c.defended = tag.getLong("defended");
        c.intercepted = tag.getDouble("intercepted");
        c.dealt = tag.getDouble("dealt");
        c.proficiency = tag.getDouble("proficiency");
        c.lastFight = tag.getLong("lastFight");
        c.dormantSince = tag.getLong("dormantSince");
        c.wakeAt = tag.getLong("wakeAt");
        c.emptySince = tag.getLong("emptySince");
        c.imbuedUntil = tag.getLong("imbuedUntil");
        c.invested = tag.getDouble("invested");
        return c;
    }

    private static <E extends Enum<E>> E named(E[] all, String name, E otherwise) {
        for (E one : all) {
            if (one.name().equals(name)) {
                return one;
            }
        }
        return otherwise;
    }
}
