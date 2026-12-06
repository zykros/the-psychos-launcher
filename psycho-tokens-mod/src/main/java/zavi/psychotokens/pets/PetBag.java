package zavi.psychotokens.pets;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What each player has to do with pets, kept with the world so it survives
 * restarts: which pets they own (and how many times each has been pulled),
 * which one is out, and the storage all their pets share.
 *
 * The storage starts at nine slots and grows by nine each level. Pulling a
 * pet already owned adds towards the next level, and each level needs more
 * than the last.
 */
public final class PetBag extends PersistentState {
    public static final int SLOTS_A_LEVEL = 9, TOP_LEVEL = 30, PAGE = 45;

    /** One player's pets and storage. */
    public static final class Of {
        public final Map<String, Integer> owned = new LinkedHashMap<>(); // pet id -> times pulled
        public String active = "";
        public boolean pickup = true;
        public int level = 1;     // storage level
        public int progress;      // towards the next
        public int sinceBest;     // pulls since a legendary or better (the pity count)
        public final List<ItemStack> storage = new ArrayList<>(); // always TOP_LEVEL * SLOTS_A_LEVEL long
        // The pet grave: after a death the pet waits there and the storage is locked (see PetGraves).
        public String waitWorld = "";  // the dimension it waits in; "" when it is not waiting
        public double waitX, waitY, waitZ;
        public String waitPet = "", waitOwner = "";
        public long waitSince;         // the world's time at the death
        public boolean waitSettled;    // whether its place beside the grave has been found yet

        public boolean waiting() {
            return !waitWorld.isEmpty();
        }

        Of() {
            for (int i = 0; i < TOP_LEVEL * SLOTS_A_LEVEL; i++) {
                storage.add(ItemStack.EMPTY);
            }
        }

        public int capacity() {
            return level * SLOTS_A_LEVEL;
        }

        /** How much a level needs: one more each time. */
        public int needed() {
            return level >= TOP_LEVEL ? 0 : level;
        }

        public int used() {
            int n = 0;
            for (int i = 0; i < capacity(); i++) {
                n += storage.get(i).isEmpty() ? 0 : 1;
            }
            return n;
        }

        /** Adds towards a bigger storage; returns how many levels were gained. */
        public int addProgress(int amount) {
            int gained = 0;
            progress += amount;
            while (level < TOP_LEVEL && progress >= needed()) {
                progress -= needed();
                level++;
                gained++;
            }
            if (level >= TOP_LEVEL) {
                progress = 0;
            }
            return gained;
        }

        /** Puts as much of a stack as fits into the storage (topping up stacks first); returns how many went in. */
        public int store(ItemStack stack) {
            int before = stack.getCount();
            for (int i = 0; i < capacity() && !stack.isEmpty(); i++) {
                ItemStack there = storage.get(i);
                if (!there.isEmpty() && ItemStack.areItemsAndComponentsEqual(there, stack) && there.getCount() < there.getMaxCount()) {
                    int move = Math.min(stack.getCount(), there.getMaxCount() - there.getCount());
                    there.increment(move);
                    stack.decrement(move);
                }
            }
            for (int i = 0; i < capacity() && !stack.isEmpty(); i++) {
                if (storage.get(i).isEmpty()) {
                    storage.set(i, stack.copyAndEmpty());
                }
            }
            return before - stack.getCount();
        }

        public boolean hasRoomFor(ItemStack stack) {
            for (int i = 0; i < capacity(); i++) {
                ItemStack there = storage.get(i);
                if (there.isEmpty() || (ItemStack.areItemsAndComponentsEqual(there, stack) && there.getCount() < there.getMaxCount())) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final Type<PetBag> TYPE = new Type<>(PetBag::new, PetBag::read, null);
    private final Map<UUID, Of> players = new HashMap<>();

    public static PetBag in(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, "psychotokens_pets");
    }

    public static Of of(ServerPlayerEntity player) {
        PetBag bag = in(player.getServer());
        return bag.players.computeIfAbsent(player.getUuid(), k -> new Of());
    }

    /** Everybody's, by player (for the pet graves, which also stand while their owner is away). */
    public static Map<UUID, Of> everyone(MinecraftServer server) {
        return in(server).players;
    }

    /** Call after changing anything, so it is saved. */
    public static void changed(ServerPlayerEntity player) {
        in(player.getServer()).markDirty();
    }

    /** Forgets a player's pets and storage (for the tests). */
    public static void clear(ServerPlayerEntity player) {
        PetBag bag = in(player.getServer());
        bag.players.remove(player.getUuid());
        bag.markDirty();
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        NbtCompound all = new NbtCompound();
        players.forEach((id, of) -> {
            NbtCompound p = new NbtCompound();
            NbtCompound owned = new NbtCompound();
            of.owned.forEach(owned::putInt);
            p.put("owned", owned);
            p.putString("active", of.active);
            p.putBoolean("pickup", of.pickup);
            p.putInt("level", of.level);
            p.putInt("progress", of.progress);
            p.putInt("sinceBest", of.sinceBest);
            NbtList items = new NbtList();
            for (int i = 0; i < of.storage.size(); i++) {
                ItemStack stack = of.storage.get(i);
                if (!stack.isEmpty()) {
                    NbtCompound slot = new NbtCompound();
                    slot.putInt("slot", i);
                    slot.put("item", stack.encode(registries));
                    items.add(slot);
                }
            }
            p.put("storage", items);
            if (of.waiting()) {
                NbtCompound w = new NbtCompound();
                w.putString("world", of.waitWorld);
                w.putDouble("x", of.waitX);
                w.putDouble("y", of.waitY);
                w.putDouble("z", of.waitZ);
                w.putString("pet", of.waitPet);
                w.putString("owner", of.waitOwner);
                w.putLong("since", of.waitSince);
                w.putBoolean("settled", of.waitSettled);
                p.put("waiting", w);
            }
            all.put(id.toString(), p);
        });
        nbt.put("players", all);
        return nbt;
    }

    static PetBag read(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        PetBag bag = new PetBag();
        NbtCompound all = nbt.getCompound("players");
        for (String key : all.getKeys()) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            NbtCompound p = all.getCompound(key);
            Of of = new Of();
            NbtCompound owned = p.getCompound("owned");
            for (String pet : owned.getKeys()) {
                if (Pets.byId(pet) != null) {
                    of.owned.put(pet, owned.getInt(pet));
                }
            }
            of.active = Pets.byId(p.getString("active")) == null ? "" : p.getString("active");
            of.pickup = !p.contains("pickup") || p.getBoolean("pickup");
            of.level = Math.max(1, Math.min(TOP_LEVEL, p.getInt("level")));
            of.progress = Math.max(0, p.getInt("progress"));
            of.sinceBest = Math.max(0, p.getInt("sinceBest"));
            NbtList items = p.getList("storage", NbtElement.COMPOUND_TYPE);
            for (int i = 0; i < items.size(); i++) {
                NbtCompound slot = items.getCompound(i);
                int at = slot.getInt("slot");
                if (at >= 0 && at < of.storage.size()) {
                    // An item from a mod that has since been removed cannot be read back: it is dropped, not a crash.
                    ItemStack.fromNbt(registries, slot.getCompound("item")).ifPresent(stack -> of.storage.set(at, stack));
                }
            }
            if (p.contains("waiting", NbtElement.COMPOUND_TYPE)) {
                NbtCompound w = p.getCompound("waiting");
                of.waitWorld = w.getString("world");
                of.waitX = w.getDouble("x");
                of.waitY = w.getDouble("y");
                of.waitZ = w.getDouble("z");
                of.waitPet = w.getString("pet");
                of.waitOwner = w.getString("owner");
                of.waitSince = w.getLong("since");
                of.waitSettled = w.getBoolean("settled");
            }
            bag.players.put(id, of);
        }
        return bag;
    }

    /** Writes and reads everything back, as a restart would (for the tests). */
    public static Of afterRestart(ServerPlayerEntity player) {
        var registries = player.getServer().getRegistryManager();
        return read(in(player.getServer()).writeNbt(new NbtCompound(), registries), registries).players.get(player.getUuid());
    }
}
