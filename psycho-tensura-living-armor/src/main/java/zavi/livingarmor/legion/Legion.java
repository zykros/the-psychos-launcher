package zavi.livingarmor.legion;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Config;
import zavi.livingarmor.Early;
import zavi.livingarmor.Gear;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.race.Deeds;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The rules of raising, keeping and losing constructs. Everything here
 * runs on the server and takes nothing on trust: a player's game only
 * ever asks, by naming inventory slots and construct ids, and every ask
 * is checked against who they are, what they carry and what they can
 * afford.
 */
public final class Legion {
    /** The bodies now in the world, by construct id. */
    public static final Map<UUID, ConstructEntity> BODIES = new HashMap<>();
    /** When each owner left the game (server ticks), for those who have. */
    private static final Map<UUID, Long> LEFT = new HashMap<>();

    /** For the tests: owners who count as being in the game though they are in nobody's player list. */
    public static final Map<UUID, LivingEntity> STAND_INS = new HashMap<>();

    private Legion() {}

    public enum Raised {
        OK, NOT_A_LIVING_ARMOR, NOT_A_FULL_SET, TOO_MANY, NO_CAPACITY, NO_MAGICULES, NOT_NOW;

        public Component say() {
            return Component.translatable("psycho_living_armor.raise." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    public static LegionState state(MinecraftServer server) {
        return LegionState.of(server);
    }

    public static ConstructEntity body(UUID id) {
        ConstructEntity body = BODIES.get(id);
        if (body != null && (body.isRemoved() || !body.isAlive())) {
            BODIES.remove(id);
            return null;
        }
        return body;
    }

    /** How many constructs an owner has in service (in the world or worn), and the capacity they take up. */
    public static int serving(MinecraftServer server, UUID owner) {
        int count = 0;
        for (Construct c : state(server).of(owner)) {
            if (c.life != Construct.Life.DORMANT) {
                count++;
            }
        }
        return count;
    }

    public static double used(MinecraftServer server, UUID owner, Stage stage) {
        double used = 0;
        for (Construct c : state(server).of(owner)) {
            if (c.life != Construct.Life.DORMANT) {
                used += Stats.of(c, stage).capacity();
            }
        }
        return used;
    }

    /** The most constructs an owner may have in service, and the capacity they may fill. */
    public static int most(LivingEntity owner, Stage stage) {
        return stage.numbers().constructs + Bonus.constructs(owner);
    }

    public static double capacity(LivingEntity owner, Stage stage) {
        return stage.numbers().capacity + Bonus.capacity(owner, stage);
    }

    /** The owner of constructs by id, if they are here: a player in the game, or a stand-in in a test. */
    public static LivingEntity owner(MinecraftServer server, UUID id) {
        LivingEntity owner = server == null || id == null ? null : server.getPlayerList().getPlayer(id);
        if (owner == null && id != null && STAND_INS.containsKey(id) && !STAND_INS.get(id).isRemoved()) {
            owner = STAND_INS.get(id);
        }
        return owner;
    }

    /**
     * Raises a construct from six inventory slots the player's game named:
     * helmet, chestplate, leggings, boots, then weapon and off hand (-1 for
     * none of the last two). On success exactly those items have left the
     * inventory and are the construct's; on anything else nothing has
     * changed at all.
     */
    public static Raised raise(ServerPlayer player, int[] slots) {
        Stage stage = T.stage(player);
        if (stage == null) {
            return Raised.NOT_A_LIVING_ARMOR;
        }
        if (!player.isAlive() || player.isSpectator()) {
            return Raised.NOT_NOW;
        }
        ItemStack[] chosen = chosen(player.getInventory(), slots);
        if (chosen == null) {
            return Raised.NOT_A_FULL_SET;
        }
        MinecraftServer server = player.getServer();
        Stats stats = Stats.of(chosen, stage, Construct.Role.NONE, 0);
        if (serving(server, player.getUUID()) >= most(player, stage)) {
            return Raised.TOO_MANY;
        }
        if (used(server, player.getUUID(), stage) + stats.capacity() > capacity(player, stage) + 1.0e-6) {
            return Raised.NO_CAPACITY;
        }
        double cost = Economy.create(T.maxMagicule(player), stage.numbers().capacity, stats) * Bonus.createCost(player);
        if (!T.canPay(player, cost)) {
            return Raised.NO_MAGICULES;
        }
        // from here on nothing can fail: pay, take the items, make the record
        T.pay(player, cost);
        Construct c = new Construct();
        c.owner = player.getUUID();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < 6; i++) {
            if (slots[i] >= 0) {
                c.gear[i] = inventory.removeItem(slots[i], 1);
            }
        }
        c.born = player.level().getGameTime();
        c.reserve = stats.reserve();
        c.invested = cost;
        c.dimension = player.level().dimension();
        Vec3 at = beside((ServerLevel) player.level(), player.position(), player.getRandom());
        c.x = at.x;
        c.y = at.y;
        c.z = at.z;
        state(server).add(c);
        embody((ServerLevel) player.level(), c, at, stage);
        zavi.livingarmor.Sounds.at(player.level(), at, "raise", 1f, 1f);
        Deeds.add(player, Deeds.COMMANDED, 1);
        player.inventoryMenu.broadcastChanges();
        return Raised.OK;
    }

    /** The six stacks the slots name, as they would be taken (one of each), or null if they do not make a construct. Changes nothing. */
    public static ItemStack[] chosen(Inventory inventory, int[] slots) {
        if (slots == null || slots.length != 6) {
            return null;
        }
        ItemStack[] chosen = new ItemStack[6];
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 6; i++) {
            int slot = slots[i];
            if (slot < 0) {
                if (i < 4) {
                    return null;
                }
                chosen[i] = ItemStack.EMPTY;
                continue;
            }
            // from the pack or the off hand only: what a Living Armor wears is its own body
            if (slot >= inventory.getContainerSize() || slot >= 36 && slot != 40 || !seen.add(slot)) {
                return null;
            }
            ItemStack stack = inventory.getItem(slot);
            if (!fits(stack, i)) {
                return null;
            }
            chosen[i] = stack.copyWithCount(1);
        }
        return chosen;
    }

    /** May this stack go in a construct's slot (0 to 3 the armor from the head down, 4 the weapon, 5 the off hand)? */
    public static boolean fits(ItemStack stack, int place) {
        if (stack.isEmpty()) {
            return false;
        }
        if (place < 4) {
            EquipmentSlot slot = Construct.SLOTS[place];
            return Gear.slotOf(stack) == slot && (stack.getItem() instanceof net.minecraft.world.item.ArmorItem || Gear.armor(stack, slot) > 0);
        }
        // anything that is not itself worn may be held; a shield or a second weapon in the off hand
        return !Gear.slotOf(stack).isArmor();
    }

    /** Gives a record a body in the world. */
    public static ConstructEntity embody(ServerLevel level, Construct c, Vec3 at, Stage stage) {
        ConstructEntity old = body(c.id);
        if (old != null) {
            return old;
        }
        if (level.getEntity(c.id) instanceof ConstructEntity there && there.isAlive()) {
            there.adopt(c, stage);
            BODIES.put(c.id, there);
            return there;
        }
        ConstructEntity body = new ConstructEntity(Early.CONSTRUCT, level);
        body.setUUID(c.id);
        body.moveTo(at.x, at.y, at.z, level.random.nextFloat() * 360, 0);
        body.adopt(c, stage);
        float health = body.getHealth();
        if (!level.addFreshEntity(body)) {
            return null;
        }
        // Tensura mends a creature a little as it enters the world; a construct comes back exactly as it left
        body.setHealth(health);
        c.dimension = level.dimension();
        c.x = at.x;
        c.y = at.y;
        c.z = at.z;
        BODIES.put(c.id, body);
        return body;
    }

    /** A spot near a place where a construct can stand: floor under it, room for it, no water or lava. */
    public static Vec3 beside(ServerLevel level, Vec3 where, RandomSource random) {
        BlockPos middle = BlockPos.containing(where);
        for (int i = 0; i < 16; i++) {
            BlockPos pos = middle.offset(random.nextInt(7) - 3, random.nextInt(3) - 1, random.nextInt(7) - 3);
            Vec3 at = Vec3.atBottomCenterOf(pos);
            if (!level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty() && level.getFluidState(pos).isEmpty()
                    && level.noCollision(Early.CONSTRUCT.getDimensions().makeBoundingBox(at))) {
                return at;
            }
        }
        return where;
    }

    /** A body has left the world, for whatever reason. */
    static void gone(ConstructEntity body) {
        BODIES.remove(body.getUUID(), body);
    }

    /** A construct has fallen: it and everything it wore are no more. */
    static void fell(ConstructEntity body, DamageSource source) {
        Construct c = body.record;
        MinecraftServer server = body.getServer();
        if (c == null || server == null) {
            return;
        }
        for (EquipmentSlot slot : Construct.SLOTS) {
            body.setItemSlot(slot, ItemStack.EMPTY);
        }
        state(server).remove(c.id);
        BODIES.remove(c.id);
        body.record = null;
        ServerPlayer owner = server.getPlayerList().getPlayer(c.owner);
        if (owner != null) {
            owner.sendSystemMessage(Component.translatable("psycho_living_armor.fell", name(c)).withStyle(net.minecraft.ChatFormatting.RED));
        }
    }

    public static Component name(Construct c) {
        return c.name.isEmpty() ? Component.translatable("entity.psycho_living_armor.animated_armor") : Component.literal(c.name);
    }

    /** A construct has struck a foe for this much. */
    public static void struck(ConstructEntity body, LivingEntity foe, double harm) {
        Construct c = body.record;
        if (c == null) {
            return;
        }
        c.dealt += harm;
        c.proficiency += harm * 0.05;
        if (!foe.isAlive()) {
            felled(body, foe);
        }
    }

    /** A construct has felled a foe (told once, from its own blow or from the game's death event). */
    private static final Map<UUID, Long> COUNTED = new HashMap<>();

    public static void felled(ConstructEntity body, LivingEntity foe) {
        Construct c = body.record;
        if (c == null) {
            return;
        }
        long now = body.level().getGameTime();
        Long before = COUNTED.put(foe.getUUID(), now);
        if (before != null && now - before < 200) {
            return;
        }
        if (COUNTED.size() > 512) {
            COUNTED.values().removeIf(t -> now - t > 200);
        }
        c.kills++;
        c.proficiency += 2 + Math.min(20, foe.getMaxHealth() / 10);
        Mending.onKill(body, foe);
        LivingEntity owner = body.getOwner();
        if (owner != null && T.isArmor(owner)) {
            Deeds.add(owner, Deeds.CONSTRUCT_KILLS, 1);
            Deeds.add(owner, Deeds.COMMANDED, 1);
            double mine = T.ep(owner);
            if (mine > 0 && T.existence(foe).getEP() >= mine * Config.get().evolving.strongFoeShare) {
                Deeds.add(owner, Deeds.STRONG_KILLS, 1);
            }
            if (c.veteran()) {
                Deeds.set(owner, Deeds.VETERANS, Math.max(Deeds.of(owner, Deeds.VETERANS), veterans(body.getServer(), c.owner)));
            }
        }
    }

    public static int veterans(MinecraftServer server, UUID owner) {
        int veterans = 0;
        for (Construct c : state(server).of(owner)) {
            if (c.veteran()) {
                veterans++;
            }
        }
        return veterans;
    }

    // ---- the passing of time ----

    public static void left(ServerPlayer player) {
        LEFT.put(player.getUUID(), (long) player.getServer().getTickCount());
        zavi.livingarmor.net.Net.WATCHING.remove(player.getUUID());
        for (Construct c : state(player.getServer()).of(player.getUUID())) {
            ConstructEntity body = body(c.id);
            if (body != null) {
                body.store();
            }
        }
        state(player.getServer()).setDirty();
    }

    public static void joined(ServerPlayer player) {
        LEFT.remove(player.getUUID());
    }

    /** Before the world is saved for the last time: every body tells its record how it stands. */
    public static void stopping(MinecraftServer server) {
        for (ConstructEntity body : new ArrayList<>(BODIES.values())) {
            body.store();
        }
        state(server).setDirty();
    }

    public static void stopped() {
        BODIES.clear();
        LEFT.clear();
        COUNTED.clear();
        Commanders.forget();
    }

    /** Once a second, for the whole server. */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) {
            return;
        }
        LegionState state = state(server);
        if (state.all().isEmpty()) {
            return;
        }
        Set<UUID> owners = new HashSet<>();
        for (Construct c : state.all()) {
            owners.add(c.owner);
        }
        double away = Config.get().legion.ownerAwaySeconds * 20;
        for (UUID id : owners) {
            LivingEntity owner = server.getPlayerList().getPlayer(id);
            if (owner == null && STAND_INS.containsKey(id) && !STAND_INS.get(id).isRemoved()) {
                owner = STAND_INS.get(id);
            }
            if (owner != null) {
                second(owner);
                continue;
            }
            // the owner is away: after a while their constructs fade, to be back when they are
            Long left = LEFT.get(id);
            if (left == null || server.getTickCount() - left >= away) {
                for (Construct c : state.of(id)) {
                    ConstructEntity body = body(c.id);
                    if (body != null) {
                        body.withdraw();
                    }
                }
            }
        }
        state.setDirty();
    }

    /** Once a second for one owner who is here: bodies for those that should have one, the upkeep, the time served. */
    public static void second(LivingEntity owner) {
        MinecraftServer server = owner.getServer();
        if (server == null) {
            return;
        }
        Stage stage = T.stage(owner);
        List<Construct> mine = state(server).of(owner.getUUID());
        if (stage == null) {
            // no longer a Living Armor: what it raised sleeps until it is one again
            for (Construct c : mine) {
                if (c.life == Construct.Life.ACTIVE) {
                    Dormancy.sleep(server, c, owner.level().getGameTime());
                }
            }
            return;
        }
        Config.Legion n = Config.get().legion;
        long now = owner.level().getGameTime();
        boolean present = owner.isAlive() && !(owner instanceof ServerPlayer player && player.isSpectator() && !Attached.is(player));
        double upkeep = 0, greatest = T.maxMagicule(owner);
        for (Construct c : mine) {
            if (c.life == Construct.Life.DORMANT) {
                Dormancy.second(owner, c, stage, now);
                continue;
            }
            if (c.life == Construct.Life.ATTACHED) {
                continue;
            }
            ConstructEntity body = body(c.id);
            if (body == null) {
                body = appear(owner, c, stage, present);
            } else {
                body.stage = stage;
                if (present && follows(c) && (body.level() != owner.level() || body.distanceToSqr(owner) > n.bringCloserBeyond * n.bringCloserBeyond)) {
                    // like a tamed wolf: one that has fallen far behind is brought to its owner's side
                    if (body.getTarget() == null || body.level() != owner.level()) {
                        body.store();
                        body.discard();
                        body = embody((ServerLevel) owner.level(), c, beside((ServerLevel) owner.level(), owner.position(), owner.getRandom()), stage);
                    }
                }
            }
            if (body == null) {
                continue;
            }
            c.served++;
            if (body.getHealth() < body.getMaxHealth() * 0.3f && owner.level().getGameTime() / 20 % 2 == 0 && body.level() instanceof ServerLevel smoky) {
                // a badly damaged construct shows it: its spirit leaks
                smoky.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL, body.getX(), body.getY() + 1.1, body.getZ(), 2, 0.2, 0.3, 0.2, 0.01);
            }
            Stats stats = Stats.of(c, stage);
            upkeep += Economy.upkeep(greatest, stage.numbers().capacity, stats) * Bonus.upkeep(owner, stats);
        }
        if (upkeep > 0) {
            double paid = T.take(owner, upkeep);
            if (paid + 1.0e-6 < upkeep) {
                starve(owner, mine, stage, (upkeep - paid) / upkeep, now);
            } else {
                for (Construct c : mine) {
                    c.emptySince = c.reserve <= 0 ? c.emptySince : 0;
                }
            }
        }
        Commanders.second(owner, mine);
        Formations.second(owner, mine, stage);
        zavi.livingarmor.net.Net.legion(owner, false);
    }

    private static boolean follows(Construct c) {
        return c.move == Construct.Move.FOLLOW || c.move == Construct.Move.RETREAT && c.anchor == null || c.move == Construct.Move.ASSIST && c.ward == null;
    }

    /** A body for a record that has none: beside its owner if it follows them, else where it was left, if that place is awake. */
    private static ConstructEntity appear(LivingEntity owner, Construct c, Stage stage, boolean present) {
        if (follows(c)) {
            if (!present) {
                return null;
            }
            ServerLevel level = (ServerLevel) owner.level();
            return embody(level, c, beside(level, owner.position(), owner.getRandom()), stage);
        }
        ServerLevel level = owner.getServer().getLevel(c.dimension);
        if (level == null) {
            return null;
        }
        BlockPos pos = BlockPos.containing(c.x, c.y, c.z);
        if (!level.isPositionEntityTicking(pos)) {
            return null;
        }
        return embody(level, c, new Vec3(c.x, c.y, c.z), stage);
    }

    /** The owner could not pay this share of the upkeep: the constructs pay from their own reserves, at a worse rate, and one that runs dry falls dormant in time. */
    private static void starve(LivingEntity owner, List<Construct> mine, Stage stage, double unpaid, long now) {
        Config.Legion n = Config.get().legion;
        for (Construct c : mine) {
            if (c.life != Construct.Life.ACTIVE || body(c.id) == null) {
                continue;
            }
            double due = Economy.upkeep(T.maxMagicule(owner), stage.numbers().capacity, Stats.of(c, stage)) * unpaid * n.starvedReserveTimes;
            c.reserve = Math.max(0, c.reserve - due);
            if (c.reserve <= 0) {
                if (c.emptySince == 0) {
                    c.emptySince = now;
                    c.move = Construct.Move.RETREAT;
                } else if (now - c.emptySince >= n.starvedDormantSeconds * 20) {
                    Dormancy.sleep(owner.getServer(), c, now);
                    if (owner instanceof ServerPlayer player) {
                        player.sendSystemMessage(Component.translatable("psycho_living_armor.starved", name(c)).withStyle(net.minecraft.ChatFormatting.GOLD));
                    }
                }
            }
        }
    }
}
