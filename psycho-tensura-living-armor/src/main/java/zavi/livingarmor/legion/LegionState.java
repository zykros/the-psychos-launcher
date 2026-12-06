package zavi.livingarmor.legion;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every construct in the world, kept with the overworld
 * (data/psycho_living_armor.dat). Chunks and players may come and go: a
 * construct is whatever this says it is.
 */
public final class LegionState extends SavedData {
    private final Map<UUID, Construct> all = new LinkedHashMap<>();
    /** Each owner's squads by number (1 to 8), as they named them. */
    private final Map<UUID, Map<Integer, String>> squads = new LinkedHashMap<>();
    /** Each owner's formation, by name. */
    private final Map<UUID, String> formations = new LinkedHashMap<>();
    /** Where each owner stood when they called their formation (the middle of a circle). */
    private final Map<UUID, net.minecraft.core.BlockPos> formationsAt = new LinkedHashMap<>();

    private static final Factory<LegionState> FACTORY = new Factory<>(LegionState::new, LegionState::load, null);

    public static LegionState of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "psycho_living_armor");
    }

    public Construct get(UUID id) {
        return id == null ? null : all.get(id);
    }

    public Collection<Construct> all() {
        return all.values();
    }

    /** An owner's constructs, oldest first. */
    public List<Construct> of(UUID owner) {
        List<Construct> mine = new ArrayList<>();
        for (Construct c : all.values()) {
            if (c.owner.equals(owner)) {
                mine.add(c);
            }
        }
        mine.sort(Comparator.comparingLong((Construct c) -> c.born).thenComparing(c -> c.id));
        return mine;
    }

    public void add(Construct c) {
        all.put(c.id, c);
        setDirty();
    }

    public void remove(UUID id) {
        if (all.remove(id) != null) {
            setDirty();
        }
    }

    public Map<Integer, String> squads(UUID owner) {
        return squads.computeIfAbsent(owner, o -> new LinkedHashMap<>());
    }

    public String formation(UUID owner) {
        return formations.getOrDefault(owner, "");
    }

    public net.minecraft.core.BlockPos formationAt(UUID owner) {
        return formationsAt.get(owner);
    }

    public void formationAt(UUID owner, net.minecraft.core.BlockPos at) {
        formationsAt.put(owner, at.immutable());
    }

    public void formation(UUID owner, String name) {
        formations.put(owner, name);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Construct c : all.values()) {
            list.add(c.save(registries));
        }
        tag.put("constructs", list);
        ListTag owners = new ListTag();
        java.util.Set<UUID> known = new java.util.LinkedHashSet<>(squads.keySet());
        known.addAll(formations.keySet());
        for (UUID owner : known) {
            CompoundTag one = new CompoundTag();
            one.putUUID("owner", owner);
            one.putString("formation", formation(owner));
            if (formationsAt.get(owner) != null) {
                one.putLong("formationAt", formationsAt.get(owner).asLong());
            }
            CompoundTag names = new CompoundTag();
            squads(owner).forEach((number, name) -> names.putString(String.valueOf(number), name));
            one.put("squads", names);
            owners.add(one);
        }
        tag.put("owners", owners);
        return tag;
    }

    public static LegionState load(CompoundTag tag, HolderLookup.Provider registries) {
        LegionState state = new LegionState();
        ListTag list = tag.getList("constructs", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            Construct c = Construct.load(list.getCompound(i), registries);
            if (c != null) {
                state.all.put(c.id, c);
            }
        }
        ListTag owners = tag.getList("owners", Tag.TAG_COMPOUND);
        for (int i = 0; i < owners.size(); i++) {
            CompoundTag one = owners.getCompound(i);
            if (!one.hasUUID("owner")) {
                continue;
            }
            UUID owner = one.getUUID("owner");
            state.formations.put(owner, one.getString("formation"));
            if (one.contains("formationAt")) {
                state.formationsAt.put(owner, net.minecraft.core.BlockPos.of(one.getLong("formationAt")));
            }
            CompoundTag names = one.getCompound("squads");
            for (String key : names.getAllKeys()) {
                try {
                    state.squads(owner).put(Integer.parseInt(key), names.getString(key));
                } catch (NumberFormatException ignored) {
                    // not a squad number: left out
                }
            }
        }
        return state;
    }
}
