package zavi.psychotokens.pets;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import zavi.psychotokens.Graves;
import zavi.psychotokens.Portals;
import zavi.psychotokens.PsychoTokens;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The pet grave. When a player dies, their pet does not come back with
 * them: it stays where they died, beside their grave, asleep, and the pet
 * storage is locked until its owner walks back and clicks it.
 *
 * Nothing is ever taken out of the storage for this. The items stay in the
 * saved storage the whole time; only the way in is shut. Nobody but the
 * owner can open it again, and an operator can call the pet back
 * ("/psychotokens pets recall <player>") if the place cannot be reached.
 */
public final class PetGraves {
    /** Universal Graves' grave manager (the tests point this at a stand-in). */
    public static String graveManager = "eu.pb4.graves.grave.GraveManager";
    /** The grave is looked for this long after the death, to give the graves mod time to make it. */
    private static final int SETTLE_AFTER = 40;
    private static final double SEEN_FROM = 64;

    /** A waiting pet as it stands in the world while somebody is near enough to see it. */
    private static final class Waiter {
        ServerWorld world;
        Entity body, touch, label;
    }

    private static final Map<UUID, Waiter> shown = new HashMap<>();

    private PetGraves() {}

    /** A player has died: their pet stays here and the storage is locked. */
    public static void onDeath(ServerPlayerEntity player) {
        PetBag.Of bag = PetBag.of(player);
        if (!PsychoTokens.config().petGraves || bag.owned.isEmpty() || bag.waiting()) {
            return; // (died again before fetching it: the pet stays at the first grave)
        }
        Pets.Pet pet = Pets.byId(bag.active);
        if (pet == null) { // none was out: the storage is locked all the same, and the first of their pets keeps watch
            for (String id : bag.owned.keySet()) {
                pet = Pets.byId(id);
                if (pet != null) {
                    break;
                }
            }
        }
        if (pet == null) {
            return;
        }
        ServerWorld world = player.getServerWorld();
        bag.waitWorld = world.getRegistryKey().getValue().toString();
        bag.waitX = player.getX();
        bag.waitY = Math.max(world.getBottomY() + 1, Math.min(world.getTopY() - 2, player.getY())); // not under the world, where nobody could see it
        bag.waitZ = player.getZ();
        bag.waitPet = pet.id();
        bag.waitOwner = player.getGameProfile().getName();
        bag.waitSince = world.getTime();
        bag.waitSettled = false;
        PetBag.changed(player);
        PetCompanions.refresh(player);
        player.sendMessage(Text.literal("✝ " + pet.name() + " stayed behind where you died. Your pet storage is locked until you go back and click your pet.").formatted(Formatting.RED), false);
    }

    /** Where a waiting pet is, in words. */
    public static String where(PetBag.Of bag) {
        Identifier world = Identifier.tryParse(bag.waitWorld);
        String name = world == null ? bag.waitWorld : world.getPath().replace('_', ' ');
        return "at " + (int) Math.floor(bag.waitX) + ", " + (int) Math.floor(bag.waitY) + ", " + (int) Math.floor(bag.waitZ) + " in " + name;
    }

    /** What a player is told when they try to use what is locked. */
    public static String locked(PetBag.Of bag) {
        Pets.Pet pet = Pets.byId(bag.waitPet);
        return (pet == null ? "Your pet" : pet.name()) + " is waiting at your grave, " + where(bag) + ". Go back and click it to unlock your pet storage.";
    }

    /** Tells a player whose pet is waiting where it is (nothing if it is not). */
    public static void remind(ServerPlayerEntity player) {
        PetBag.Of bag = PetBag.of(player);
        if (bag.waiting()) {
            player.sendMessage(Text.literal("✝ " + locked(bag)).formatted(Formatting.RED), false);
        }
    }

    /** Once every half second: finds each waiting pet its place by the grave, and shows those somebody is near. */
    public static void tick(MinecraftServer server) {
        if (server.getTicks() % 10 != 4) {
            return;
        }
        for (Map.Entry<UUID, PetBag.Of> e : PetBag.everyone(server).entrySet()) {
            if (e.getValue().waiting()) {
                ServerWorld world = worldOf(server, e.getValue());
                look(server, e.getKey(), e.getValue(), world == null ? List.of() : world.getPlayers());
            }
        }
        for (Iterator<Map.Entry<UUID, Waiter>> it = shown.entrySet().iterator(); it.hasNext(); ) { // no longer waiting: gone
            Map.Entry<UUID, Waiter> e = it.next();
            PetBag.Of bag = PetBag.everyone(server).get(e.getKey());
            if (bag == null || !bag.waiting()) {
                clear(e.getValue());
                it.remove();
            }
        }
    }

    private static ServerWorld worldOf(MinecraftServer server, PetBag.Of bag) {
        Identifier id = Identifier.tryParse(bag.waitWorld);
        return id == null ? null : server.getWorld(RegistryKey.of(RegistryKeys.WORLD, id));
    }

    private static void look(MinecraftServer server, UUID owner, PetBag.Of bag, List<ServerPlayerEntity> lookers) {
        ServerWorld world = worldOf(server, bag);
        Pets.Pet pet = Pets.byId(bag.waitPet);
        Vec3d at = new Vec3d(bag.waitX, bag.waitY, bag.waitZ);
        boolean near = false;
        if (world != null && pet != null) {
            for (ServerPlayerEntity p : lookers) {
                near |= !p.isSpectator() && p.getServerWorld() == world && p.squaredDistanceTo(at) < SEEN_FROM * SEEN_FROM;
            }
        }
        BlockPos block = BlockPos.ofFloored(at);
        near &= world != null && world.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
        Waiter w = shown.get(owner);
        if (!near) {
            if (w != null) {
                clear(w);
                shown.remove(owner);
            }
            return;
        }
        if (!bag.waitSettled && world.getTime() - bag.waitSince >= SETTLE_AFTER) { // beside the grave if there is one, else beside where they died
            RegistryKey<World> key = world.getRegistryKey();
            BlockPos grave = Graves.graveNear(graveManager, owner, key, block);
            Graves.Landing spot = Graves.beside(world, grave != null ? grave : block, 0);
            bag.waitX = spot.pos().x;
            bag.waitY = spot.pos().y;
            bag.waitZ = spot.pos().z;
            bag.waitSettled = true;
            PetBag.in(server).markDirty();
            at = spot.pos();
        }
        if (w == null) {
            w = new Waiter();
            w.world = world;
            shown.put(owner, w);
        }
        if (w.body == null || w.body.isRemoved()) {
            w.body = PetCompanions.picture(world, pet, Pets.ASLEEP, at);
        }
        if (w.touch == null || w.touch.isRemoved()) {
            w.touch = PetCompanions.touchBox(world, pet, at);
        }
        if (w.label == null || w.label.isRemoved()) {
            String text = "✝ " + bag.waitOwner + "'s " + pet.name() + "\nwaiting for its owner";
            w.label = Portals.display(world, EntityType.TEXT_DISPLAY, at.add(0, pet.rarity().size + 0.55, 0), nbt -> {
                nbt.putString("billboard", "center");
                nbt.put("transformation", Portals.scale(0.6f));
                nbt.putString("text", Text.Serialization.toJsonString(Text.literal(text).formatted(Formatting.GRAY), world.getRegistryManager()));
            });
        }
        float size = pet.rarity().size;
        w.body.setPosition(at.x, at.y, at.z);
        w.touch.setPosition(at.x, at.y, at.z);
        w.label.setPosition(at.x, at.y + size + 0.55, at.z);
    }

    /** A click on a waiting pet: its owner gets it and the storage back; anyone else is told whose it is. False if it is not one. */
    public static boolean touched(ServerPlayerEntity by, Entity entity) {
        for (Map.Entry<UUID, Waiter> e : shown.entrySet()) {
            Waiter w = e.getValue();
            if (entity != w.touch && entity != w.body) {
                continue;
            }
            PetBag.Of bag = PetBag.everyone(by.getServer()).get(e.getKey());
            if (by.getUuid().equals(e.getKey())) {
                recall(by);
            } else if (bag != null) {
                by.sendMessage(Text.literal("This pet is waiting for " + bag.waitOwner + ". Only they can take it.").formatted(Formatting.GRAY), true);
            }
            return true;
        }
        return false;
    }

    /** Gives a player their pet and storage back (their own click, or an operator's command). False if it was not waiting. */
    public static boolean recall(ServerPlayerEntity owner) {
        PetBag.Of bag = PetBag.of(owner);
        if (!bag.waiting()) {
            return false;
        }
        Pets.Pet pet = Pets.byId(bag.waitPet);
        bag.waitWorld = "";
        bag.waitPet = "";
        bag.waitOwner = "";
        bag.waitSettled = false;
        PetBag.changed(owner);
        Waiter w = shown.remove(owner.getUuid());
        if (w != null) {
            clear(w);
        }
        PetCompanions.refresh(owner);
        if (pet != null) {
            PetCompanions.sound(owner, "pet." + pet.voice() + ".happy", 0.9f, 1f);
        }
        owner.sendMessage(Text.literal("♥ " + (pet == null ? "Your pet" : pet.name()) + " is back with you. Your pet storage is unlocked.").formatted(Formatting.GREEN), false);
        return true;
    }

    private static void clear(Waiter w) {
        Portals.remove(w.body);
        Portals.remove(w.touch);
        Portals.remove(w.label);
    }

    static void stopAll() {
        shown.values().forEach(PetGraves::clear);
        shown.clear();
    }

    /** For the tests: one look at a player's waiting pet, with that player as the one who is near. */
    public static void step(ServerPlayerEntity player) {
        look(player.getServer(), player.getUuid(), PetBag.of(player), List.of(player));
    }

    /** For the tests: the waiting pet's picture, touch box and sign, or null. */
    public static Entity[] shownFor(ServerPlayerEntity player) {
        Waiter w = shown.get(player.getUuid());
        return w == null ? null : new Entity[] {w.body, w.touch, w.label};
    }
}
