package zavi.livingworld;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Monster ecology: stretches of wild land that belong to a pack of Tensura's own monsters and its leader.
 *
 * A territory is a line in the world's memory (where, whose, how old, how many, who leads); its monsters are in the
 * world only while a player is near, like travellers. Left alone it grows: young, then great, then ancient, with a
 * bigger pack, a wider ground and a stronger leader. Kill the leader and the ground changes: the pack scatters, and
 * days later either a young leader of the same kind rises or a stronger neighbour moves in.
 *
 * Where the territories are is worked out from the world's seed, cell by cell ({@link #candidate}), so the same world
 * always has them in the same places; one comes into being when somebody first gets near it.
 *
 * Nothing here looks at the player's strength. A leader's strength comes from its territory's age alone.
 */
public final class Ecology {
    private Ecology() {
    }

    /** A kind of pack: Tensura's creatures, with the plain game's nearest thing for a server without Tensura. */
    public enum Kind {
        SPIDERS("spiders", "Spider Brood", "black_spider", "knight_spider", "minecraft:spider", "minecraft:spider", "Broodmother"),
        WOLVES("wolves", "Direwolf Pack", "direwolf", "direwolf", "minecraft:wolf", "minecraft:wolf", "Alpha"),
        ANTS("ants", "Ant Colony", "giant_ant", "giant_ant", "minecraft:silverfish", "minecraft:silverfish", "Queen"),
        TIGERS("tigers", "Blade Tiger Pride", "blade_tiger", "blade_tiger", "minecraft:polar_bear", "minecraft:polar_bear", "Pridelord"),
        SERPENTS("serpents", "Serpent Nest", "evil_centipede", "tempest_serpent", "minecraft:cave_spider", "minecraft:cave_spider", "Coil"),
        LIZARDS("lizards", "Armoursaurus Herd", "armorsaurus", "armorsaurus", "minecraft:ravager", "minecraft:ravager", "Old Bull");

        public final String id, title, member, leader, plainMember, plainLeader, rank;

        Kind(String id, String title, String member, String leader, String plainMember, String plainLeader, String rank) {
            this.id = id;
            this.title = title;
            this.member = member;
            this.leader = leader;
            this.plainMember = plainMember;
            this.plainLeader = plainLeader;
            this.rank = rank;
        }

        public static Kind of(String id) {
            for (Kind k : values()) {
                if (k.id.equals(id)) {
                    return k;
                }
            }
            return null;
        }
    }

    public static final String[] STAGE = {"Young", "Great", "Ancient"};
    /** By stage: the pack's greatest number, the ground's radius, and the leader's size, health, blow and (beside Tensura) times its kind's magicules and aura. */
    static final int[] PACK = {4, 6, 9}, RADIUS = {40, 52, 64};
    static final double[] SCALE = {0.2, 0.4, 0.65}, HEALTH = {1.0, 2.0, 3.5}, BLOW = {2, 5, 9}, TIMES = {2, 4, 8};
    /** The world is cut into cells this wide; each holds one territory or none. */
    public static final int CELL = 384;
    static final Identifier MODIFIER = Identifier.of(LivingWorld.ID, "pack_leader");

    /** One territory. */
    public static final class Territory {
        public long cell;
        public int x, y, z;
        public Kind kind;
        public int stage, pack, age;
        public boolean leaderless, built;
        public long until;
        public String name = "";
        public double health = 1;
        /** Who is in the world just now (not kept): the leader, and the pack. */
        public UUID leaderBody;
        public final List<UUID> bodies = new ArrayList<>();
        public boolean shown, empowered;

        public int radius() {
            return RADIUS[stage];
        }

        public String title() {
            return STAGE[stage] + " " + kind.title;
        }

        public BlockPos centre() {
            return new BlockPos(x, y, z);
        }
    }

    /** Who of the living belongs to which territory (not kept). */
    private static final Map<UUID, Territory> OF = new HashMap<>();
    /** The territory each player was last told they stand in (not kept). */
    private static final Map<UUID, Long> INSIDE = new HashMap<>();
    private static int clock;

    public static long cellOf(int x, int z) {
        return ChunkPos.toLong(Math.floorDiv(x, CELL), Math.floorDiv(z, CELL));
    }

    private static long mix(long seed, long cell, int salt) {
        long h = seed * 0x9E3779B97F4A7C15L + cell * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        h *= 0x94D049BB133111EBL;
        return h ^ (h >>> 32);
    }

    /**
     * Where a cell's territory would be, and how old: {x, z, stage}, or null if the cell has none. The same for the same
     * world and cell, always: this must never change what it gives, or territories would move.
     */
    public static int[] candidate(long seed, int cx, int cz, double chance) {
        long cell = ChunkPos.toLong(cx, cz);
        if ((mix(seed, cell, 1) >>> 11) / (double) (1L << 53) >= chance) {
            return null;
        }
        int x = cx * CELL + CELL / 4 + (int) Math.floorMod(mix(seed, cell, 2), CELL / 2);
        int z = cz * CELL + CELL / 4 + (int) Math.floorMod(mix(seed, cell, 3), CELL / 2);
        int roll = (int) Math.floorMod(mix(seed, cell, 4), 100);
        return new int[]{x, z, roll < 50 ? 0 : roll < 85 ? 1 : 2};
    }

    /** Which pack keeps this kind of country, or null for country nobody keeps (sea, river, mushroom fields). */
    public static Kind kindFor(String biome, long pick) {
        boolean odd = (pick & 1) == 1;
        if (biome.contains("ocean") || biome.contains("river") || biome.contains("beach") || biome.contains("mushroom") || biome.contains("shore")) {
            return null;
        }
        if (biome.contains("swamp")) {
            return Kind.SERPENTS;
        }
        if (biome.contains("desert") || biome.contains("badlands")) {
            return odd ? Kind.ANTS : Kind.LIZARDS;
        }
        if (biome.contains("jungle") || biome.contains("savanna")) {
            return odd ? Kind.TIGERS : Kind.ANTS;
        }
        if (biome.contains("taiga") || biome.contains("snowy") || biome.contains("frozen") || biome.contains("grove")) {
            return Kind.WOLVES;
        }
        if (biome.contains("peaks") || biome.contains("hills") || biome.contains("slopes") || biome.contains("meadow")) {
            return odd ? Kind.LIZARDS : Kind.TIGERS;
        }
        if (biome.contains("forest")) {
            return odd ? Kind.SPIDERS : Kind.WOLVES;
        }
        return odd ? Kind.WOLVES : Kind.ANTS;   // plains and whatever another mod adds
    }

    private static final String[] FIRST = {"Skar", "Vor", "Ghal", "Zeth", "Mor", "Rakh", "Ul", "Thry", "Nokk", "Varg", "Ish", "Drem", "Kael", "Oss", "Hroth", "Yar"},
            LAST = {"nak", "rath", "ul", "essa", "ghar", "ix", "omar", "eth", "ruun", "ka", "vyr", "ash", "ond", "ikk"};

    static String name(long seed) {
        return FIRST[(int) Math.floorMod(mix(seed, 5, 5), FIRST.length)] + LAST[(int) Math.floorMod(mix(seed, 6, 6), LAST.length)];
    }

    /** Makes a territory here outright. */
    public static Territory make(WorldState state, BlockPos at, Kind kind, int stage) {
        Territory t = new Territory();
        t.cell = cellOf(at.getX(), at.getZ());
        t.x = at.getX();
        t.y = at.getY();
        t.z = at.getZ();
        t.kind = kind;
        t.stage = Math.max(0, Math.min(2, stage));
        t.pack = PACK[t.stage];
        t.name = name(at.asLong() * 31 + state.day);
        Territory old = state.territories.put(t.cell, t);
        if (old != null) {
            old.shown = false;   // (whoever calls this over a living territory puts its creatures away first: see vanish)
        }
        state.markDirty();
        return t;
    }

    // ---- the turning of the seconds ----

    public static void tick(MinecraftServer server) {
        if (++clock % 20 != 0 || !LivingWorld.settings().territories) {
            return;
        }
        WorldState state = WorldState.of(server);
        ServerWorld world = server.getOverworld();
        List<ServerPlayerEntity> players = new ArrayList<>();
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (!p.isSpectator() && p.isAlive()) {
                players.add(p);
            }
        }
        if (clock % 100 == 0) {
            for (ServerPlayerEntity p : players) {
                discover(world, state, p);
            }
        }
        for (Territory t : state.territories.values()) {
            second(world, state, t, players);
        }
        for (ServerPlayerEntity p : players) {
            Territory in = at(state, p.getBlockPos());
            Long was = INSIDE.get(p.getUuid());
            if (in == null) {
                INSIDE.remove(p.getUuid());
            } else if (was == null || was != in.cell) {
                INSIDE.put(p.getUuid(), in.cell);
                p.sendMessage(Text.literal(in.leaderless ? "The old ground of the " + in.kind.title + ". Nothing leads it now."
                        : "You enter the hunting ground of the " + in.title() + ". " + in.name + " the " + in.kind.rank + " leads it.")
                        .formatted(in.leaderless ? Formatting.GRAY : in.stage == 2 ? Formatting.RED : Formatting.GOLD), true);
            }
        }
    }

    /** The territory whose ground this is, or null. */
    public static Territory at(WorldState state, BlockPos pos) {
        for (Territory t : state.territories.values()) {
            long dx = pos.getX() - t.x, dz = pos.getZ() - t.z;
            if (dx * dx + dz * dz < (long) t.radius() * t.radius()) {
                return t;
            }
        }
        return null;
    }

    /** A player near a cell's spot brings its territory into being, if the country there will bear one. */
    static void discover(ServerWorld world, WorldState state, ServerPlayerEntity player) {
        Settings settings = LivingWorld.settings();
        int cx = Math.floorDiv(player.getBlockX(), CELL), cz = Math.floorDiv(player.getBlockZ(), CELL);
        for (int ax = cx - 1; ax <= cx + 1; ax++) {
            for (int az = cz - 1; az <= cz + 1; az++) {
                long cell = ChunkPos.toLong(ax, az);
                if (state.territories.containsKey(cell) || state.barren.contains(cell)) {
                    continue;
                }
                int[] c = candidate(world.getSeed(), ax, az, settings.territoryChance);
                if (c == null) {
                    state.barren.add(cell);
                    state.markDirty();
                    continue;
                }
                long dx = player.getBlockX() - c[0], dz = player.getBlockZ() - c[1];
                if (dx * dx + dz * dz > 104 * 104 || !world.isChunkLoaded(c[0] >> 4, c[1] >> 4)) {
                    continue;   // not near enough to judge the country yet
                }
                Kind kind = fits(world, state, c[0], c[1], cell);
                if (kind == null) {
                    state.barren.add(cell);
                } else {
                    Territory t = make(state, new BlockPos(c[0], Roads.ground(world, c[0], c[1])[0] + 1, c[1]), kind, c[2]);
                    t.name = name(world.getSeed() ^ cell);
                }
                state.markDirty();
            }
        }
    }

    /** Whether a territory may lie here: on land, away from the world's start, from every town and from the Horde's camps. */
    static Kind fits(ServerWorld world, WorldState state, int x, int z, long cell) {
        BlockPos spawn = world.getSpawnPos();
        if (Math.abs(x - spawn.getX()) < 300 && Math.abs(z - spawn.getZ()) < 300) {
            return null;
        }
        for (Roads.Place p : state.places.values()) {
            if (Math.abs(p.x - x) < 220 && Math.abs(p.z - z) < 220) {
                return null;
            }
        }
        for (long camp : state.camps.keySet()) {
            BlockPos at = BlockPos.fromLong(camp);
            if (Math.abs(at.getX() - x) < 160 && Math.abs(at.getZ() - z) < 160) {
                return null;
            }
        }
        if (Roads.ground(world, x, z)[1] != 0) {
            return null;
        }
        String biome = world.getBiome(new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z), z)).getKey().map(k -> k.getValue().getPath()).orElse("");
        return kindFor(biome, mix(world.getSeed(), cell, 7));
    }

    static void second(ServerWorld world, WorldState state, Territory t, List<ServerPlayerEntity> players) {
        double nearest = Double.MAX_VALUE;
        for (ServerPlayerEntity p : players) {
            if (p == null) {   // (a test's stand-in for somebody standing in the middle)
                nearest = 0;
                continue;
            }
            double dx = p.getX() - t.x, dz = p.getZ() - t.z;
            nearest = Math.min(nearest, dx * dx + dz * dz);
        }
        int in = t.radius() + 24, out = t.radius() + 72;
        if (!t.shown && nearest < in * in && world.isChunkLoaded(t.x >> 4, t.z >> 4)) {
            appear(world, state, t);
        } else if (t.shown && nearest > out * out) {
            vanish(world, t);
        }
        if (!t.shown) {
            return;
        }
        // Who is still there, and the wanderers called home.
        Entity leader = t.leaderBody == null ? null : world.getEntity(t.leaderBody);
        if (leader instanceof LivingEntity l && l.isAlive()) {
            t.health = Math.max(0.05, l.getHealth() / l.getMaxHealth());
            if (!t.empowered && l.age >= 6) {
                t.empowered = true;
                if (Tensura.empower(l, TIMES[t.stage])) {
                    l.setHealth((float) (l.getMaxHealth() * t.health));   // (Tensura gives more health with more EP)
                }
            }
        }
        List<UUID> all = new ArrayList<>(t.bodies);
        if (t.leaderBody != null) {
            all.add(t.leaderBody);
        }
        for (UUID id : all) {
            if (world.getEntity(id) instanceof MobEntity mob && mob.isAlive()) {
                double dx = mob.getX() - t.x, dz = mob.getZ() - t.z, far = Math.sqrt(dx * dx + dz * dz);
                if (far > t.radius() + 48) {
                    mob.setTarget(null);
                    mob.refreshPositionAndAngles(t.x + 0.5, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, t.x, t.z), t.z + 0.5, mob.getYaw(), 0);
                } else if (far > t.radius() && mob.getTarget() == null) {
                    mob.getNavigation().startMovingTo(t.x + 0.5, t.y, t.z + 0.5, 1.0);
                }
            }
        }
    }

    private static MobEntity create(ServerWorld world, String tensura, String plain) {
        Entity e = Tensura.creature(world, tensura);
        if (!(e instanceof MobEntity)) {
            e = Registries.ENTITY_TYPE.get(Identifier.of(plain)).create(world);
        }
        return e instanceof MobEntity m ? m : null;
    }

    private static MobEntity stand(ServerWorld world, Territory t, MobEntity mob, int x, int z) {
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {   // land that is not there yet has no ground to stand on: the middle is
            x = t.x + world.getRandom().nextInt(7) - 3;
            z = t.z + world.getRandom().nextInt(7) - 3;
        }
        BlockPos at = new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        mob.refreshPositionAndAngles(x + 0.5, at.getY(), z + 0.5, world.getRandom().nextFloat() * 360, 0);
        try {
            mob.initialize(world, world.getLocalDifficulty(at), SpawnReason.EVENT, null);
        } catch (RuntimeException e) {
            LivingWorld.LOG.warn("A {} would not be made ready: {}", Registries.ENTITY_TYPE.getId(mob.getType()), e.toString());
        }
        mob.setPersistent();
        mob.addCommandTag(Travel.TAG);
        Travel.LIVE.add(mob.getUuid());
        OF.put(mob.getUuid(), t);
        world.spawnEntity(mob);
        return mob;
    }

    /** Puts a territory's creatures into the world. */
    public static void appear(ServerWorld world, WorldState state, Territory t) {
        if (t.shown) {
            return;
        }
        t.shown = true;
        if (!t.built) {
            den(world, t);
            t.built = true;
            state.markDirty();
        }
        Random random = world.getRandom();
        int spread = t.radius() / 2;
        for (int i = 0; i < t.pack; i++) {
            MobEntity m = create(world, t.kind.member, t.kind.plainMember);
            if (m != null) {
                t.bodies.add(stand(world, t, m, t.x + random.nextInt(spread * 2 + 1) - spread, t.z + random.nextInt(spread * 2 + 1) - spread).getUuid());
            }
        }
        if (!t.leaderless) {
            MobEntity m = create(world, t.kind.leader, t.kind.plainLeader);
            if (m != null) {
                stand(world, t, m, t.x + 2, t.z + 2);
                crown(m, t);
                t.leaderBody = m.getUuid();
            }
        }
    }

    /** What makes a leader of one of its kind: a name, and size, health and blow by its territory's age. Beside Tensura, its magicules and aura too. */
    static void crown(MobEntity m, Territory t) {
        m.setCustomName(Text.literal(t.name + ", " + t.kind.rank + " of the " + t.title()).formatted(t.stage == 2 ? Formatting.RED : Formatting.GOLD));
        m.setCustomNameVisible(true);
        add(m.getAttributeInstance(EntityAttributes.GENERIC_SCALE), SCALE[t.stage], EntityAttributeModifier.Operation.ADD_VALUE);
        add(m.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH), HEALTH[t.stage], EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        add(m.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE), BLOW[t.stage], EntityAttributeModifier.Operation.ADD_VALUE);
        t.empowered = false;   // (its magicules and aura a moment later, once Tensura has given it any: see second)
        m.setHealth((float) (m.getMaxHealth() * t.health));
    }

    private static void add(EntityAttributeInstance on, double value, EntityAttributeModifier.Operation how) {
        if (on != null) {
            on.removeModifier(MODIFIER);
            on.addPersistentModifier(new EntityAttributeModifier(MODIFIER, value, how));
        }
    }

    /** Takes a territory's creatures out of the world again; the territory keeps count of them. */
    public static void vanish(ServerWorld world, Territory t) {
        List<UUID> all = new ArrayList<>(t.bodies);
        if (t.leaderBody != null) {
            all.add(t.leaderBody);
        }
        for (UUID id : all) {
            Entity e = world.getEntity(id);
            if (e != null) {
                e.discard();
            }
            Travel.LIVE.remove(id);
            OF.remove(id);
        }
        t.bodies.clear();
        t.leaderBody = null;
        t.shown = false;
    }

    /** The den in the middle: trampled earth, old bones, and what the kind leaves lying. Only wild ground is ever changed. */
    static void den(ServerWorld world, Territory t) {
        Random random = Random.create(t.cell * 31 + t.x);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx * dx + dz * dz > 10 || random.nextInt(5) == 0) {
                    continue;
                }
                int[] g = Roads.ground(world, t.x + dx, t.z + dz);
                if (g[1] != 0) {
                    continue;
                }
                BlockPos at = new BlockPos(t.x + dx, g[0], t.z + dz);
                world.setBlockState(at, (random.nextInt(3) == 0 ? Blocks.PODZOL : Blocks.COARSE_DIRT).getDefaultState(), 2);
                BlockPos over = at.up();
                BlockState above = world.getBlockState(over);
                if (!above.isAir() && !above.isReplaceable()) {
                    continue;
                }
                boolean middle = dx == 0 && dz == 0;
                if (middle) {
                    world.setBlockState(over, Blocks.BONE_BLOCK.getDefaultState(), 2);
                    world.setBlockState(over.up(), Blocks.BONE_BLOCK.getDefaultState(), 2);
                    world.setBlockState(over.up(2), Blocks.SKELETON_SKULL.getDefaultState(), 2);
                } else if (random.nextInt(6) == 0) {
                    world.setBlockState(over, (switch (t.kind) {
                        case SPIDERS -> Blocks.COBWEB;
                        case ANTS -> Blocks.COARSE_DIRT;
                        case SERPENTS -> Blocks.MOSS_CARPET;
                        case LIZARDS -> Blocks.COBBLESTONE;
                        default -> Blocks.BONE_BLOCK;
                    }).getDefaultState(), 2);
                } else if (above.isReplaceable() && !above.isAir()) {
                    world.setBlockState(over, Blocks.AIR.getDefaultState(), 2);
                }
            }
        }
    }

    // ---- deaths ----

    public static void onDeath(LivingEntity dead, DamageSource source) {
        Territory t = OF.remove(dead.getUuid());
        if (t == null || !(dead.getWorld() instanceof ServerWorld world)) {
            return;
        }
        Travel.LIVE.remove(dead.getUuid());
        WorldState state = WorldState.of(world.getServer());
        if (dead.getUuid().equals(t.leaderBody)) {
            ServerPlayerEntity by = source.getAttacker() instanceof ServerPlayerEntity p ? p : dead.getPrimeAdversary() instanceof ServerPlayerEntity p ? p : null;
            fell(world, state, t, by, dead.getBlockPos());
        } else if (t.bodies.remove(dead.getUuid())) {
            t.pack = Math.max(0, t.pack - 1);
            state.markDirty();
        }
    }

    /** The leader is dead: the pack scatters, the ground lies open, and whoever did it is paid and thanked. */
    public static void fell(ServerWorld world, WorldState state, Territory t, ServerPlayerEntity by, BlockPos where) {
        Settings settings = LivingWorld.settings();
        int stage = t.stage;
        String was = t.name + ", " + t.kind.rank + " of the " + t.title();
        t.leaderBody = null;
        t.leaderless = true;
        t.until = state.day + Math.max(1, settings.territoryReturnDays);
        t.health = 1;
        t.age = 0;
        // Half the pack runs for it.
        int keep = t.pack / 2;
        while (t.bodies.size() > keep) {
            UUID id = t.bodies.remove(t.bodies.size() - 1);
            Entity e = world.getEntity(id);
            if (e != null) {
                e.discard();
            }
            Travel.LIVE.remove(id);
            OF.remove(id);
        }
        t.pack = keep;
        t.stage = 0;
        state.tell(world.getServer(), was + " near " + t.x + ", " + t.z + " is dead" + (by == null ? "." : ", slain by " + by.getName().getString() + ".") + " Its pack has scattered.");
        if (by != null) {
            // What a leader that old had gathered: Tensura's magic crystals, or the plain game's stones.
            ItemStack prize = stage == 2 ? Tensura.item("medium_quality_magic_crystal", 4, new ItemStack(Items.DIAMOND, 4))
                    : Tensura.item("low_quality_magic_crystal", stage == 1 ? 6 : 3, new ItemStack(Items.AMETHYST_SHARD, stage == 1 ? 6 : 3));
            dead(world, where, prize);
            dead(world, where, Tensura.item("magic_stone", 2 + stage * 3, new ItemStack(Items.EMERALD, 2 + stage * 3)));
            // The nearest town breathes easier.
            Roads.Place near = null;
            long best = 900L * 900L;
            for (Roads.Place p : state.places.values()) {
                long dx = p.x - t.x, dz = p.z - t.z;
                if (dx * dx + dz * dz < best) {
                    best = dx * dx + dz * dz;
                    near = p;
                }
            }
            if (near != null && near.holds() != Faction.HORDE) {
                state.esteem(by, near.holds(), 2 + stage * 2, "for ridding their country of " + t.name);
            }
        }
        state.markDirty();
    }

    private static void dead(ServerWorld world, BlockPos at, ItemStack stack) {
        if (!stack.isEmpty()) {
            net.minecraft.entity.ItemEntity item = new net.minecraft.entity.ItemEntity(world, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, stack);
            item.setToDefaultPickupDelay();
            world.spawnEntity(item);
        }
    }

    // ---- the turning of the days ----

    public static void day(MinecraftServer server, WorldState state, Random random) {
        Settings settings = LivingWorld.settings();
        if (!settings.territories) {
            return;
        }
        ServerWorld world = server.getOverworld();
        for (Territory t : new ArrayList<>(state.territories.values())) {
            if (t.leaderless) {
                if (state.day >= t.until) {
                    succeed(world, state, t, random);
                }
                continue;
            }
            if (t.pack < PACK[t.stage] && random.nextInt(2) == 0) {
                t.pack++;
            }
            t.age++;
            if (t.stage < 2 && settings.territoryGrowDays > 0 && t.age >= settings.territoryGrowDays) {
                t.age = 0;
                t.stage++;
                t.pack = Math.min(PACK[t.stage], t.pack + 2);
                if (t.shown) {   // the leader is seen to grow
                    vanish(world, t);
                }
                if (t.stage == 2) {
                    state.tell(server, "The " + t.kind.title + " near " + t.x + ", " + t.z + " has grown ancient under " + t.name + ". Travellers go round.");
                }
            }
            if (t.stage == 2 && random.nextInt(4) == 0) {
                // An ancient pack is a weight on the nearest town's trade.
                for (Roads.Place p : state.places.values()) {
                    long dx = p.x - t.x, dz = p.z - t.z;
                    if (dx * dx + dz * dz < 600L * 600L && p.holds() != Faction.HORDE) {
                        state.grow(p.holds(), 0, -1);
                        break;
                    }
                }
            }
        }
    }

    /** An empty ground does not stay empty: a stronger neighbour moves in, or a young one of the old kind rises. */
    public static void succeed(ServerWorld world, WorldState state, Territory t, Random random) {
        Territory rival = null;
        for (Territory o : state.territories.values()) {
            long dx = o.x - t.x, dz = o.z - t.z;
            if (o != t && !o.leaderless && o.stage >= 1 && o.kind != t.kind && dx * dx + dz * dz < 900L * 900L && (rival == null || o.stage > rival.stage)) {
                rival = o;
            }
        }
        boolean taken = rival != null && random.nextInt(2) == 0;
        if (t.shown) {
            vanish(world, t);
        }
        Kind old = t.kind;
        if (taken) {
            t.kind = rival.kind;
        }
        t.leaderless = false;
        t.stage = 0;
        t.age = 0;
        t.pack = 3;
        t.health = 1;
        t.name = name(t.cell * 131 + state.day);
        state.tell(world.getServer(), taken ? "The " + rival.kind.title + " has spread onto the old ground of the " + old.title + " near " + t.x + ", " + t.z + "."
                : "A young " + t.kind.rank + ", " + t.name + ", has risen over the " + t.kind.title + " near " + t.x + ", " + t.z + ".");
        state.markDirty();
    }

    // ---- told to players ----

    private static String way(int dx, int dz) {
        String ns = dz < -Math.abs(dx) / 2 ? "north" : dz > Math.abs(dx) / 2 ? "south" : "";
        String ew = dx < -Math.abs(dz) / 2 ? "west" : dx > Math.abs(dz) / 2 ? "east" : "";
        return ns.isEmpty() ? ew : ew.isEmpty() ? ns : ns + "-" + ew;
    }

    public static void report(ServerPlayerEntity player) {
        WorldState state = WorldState.of(player.getServer());
        List<Territory> near = new ArrayList<>();
        for (Territory t : state.territories.values()) {
            if (Math.abs(t.x - player.getBlockX()) < 2000 && Math.abs(t.z - player.getBlockZ()) < 2000) {
                near.add(t);
            }
        }
        near.sort((a, b) -> Double.compare(player.squaredDistanceTo(a.x, player.getY(), a.z), player.squaredDistanceTo(b.x, player.getY(), b.z)));
        player.sendMessage(Text.literal("— Monster territories you know of —").formatted(Formatting.GOLD), false);
        if (near.isEmpty()) {
            player.sendMessage(Text.literal("None within 2,000 blocks. They are found by walking the wilds.").formatted(Formatting.GRAY), false);
        }
        for (Territory t : near) {
            int dx = t.x - player.getBlockX(), dz = t.z - player.getBlockZ();
            int far = (int) Math.sqrt((double) dx * dx + (double) dz * dz);
            player.sendMessage(Text.literal(t.leaderless ? t.kind.title + " (leaderless, " + t.pack + " left)" : t.title() + ", led by " + t.name + " the " + t.kind.rank + " (" + t.pack + " in the pack)")
                    .formatted(t.leaderless ? Formatting.GRAY : t.stage == 2 ? Formatting.RED : Formatting.YELLOW)
                    .append(Text.literal("  " + far + " blocks " + way(dx, dz) + "  (" + t.x + ", " + t.z + ")").formatted(Formatting.GRAY)), false);
        }
    }

    /** For whoever runs the server: a territory of this kind and age, here. */
    public static boolean create(ServerPlayerEntity player, String kind, int stage) {
        Kind k = Kind.of(kind);
        if (k == null) {
            player.sendMessage(Text.literal("No such pack. Try: spiders, wolves, ants, tigers, serpents, lizards.").formatted(Formatting.RED), false);
            return false;
        }
        WorldState state = WorldState.of(player.getServer());
        Territory old = state.territories.get(cellOf(player.getBlockX(), player.getBlockZ()));
        if (old != null) {
            vanish(player.getServerWorld(), old);
        }
        Territory t = make(state, player.getBlockPos(), k, stage);
        player.sendMessage(Text.literal("A " + t.title() + " now keeps this ground, under " + t.name + ".").formatted(Formatting.GOLD), false);
        return true;
    }

    // ---- kept with the world ----

    static NbtCompound write(WorldState state) {
        NbtCompound all = new NbtCompound();
        NbtList list = new NbtList();
        for (Territory t : state.territories.values()) {
            NbtCompound n = new NbtCompound();
            n.putLong("cell", t.cell);
            n.putInt("x", t.x);
            n.putInt("y", t.y);
            n.putInt("z", t.z);
            n.putString("kind", t.kind.id);
            n.putInt("stage", t.stage);
            n.putInt("pack", t.pack);
            n.putInt("age", t.age);
            n.putBoolean("leaderless", t.leaderless);
            n.putBoolean("built", t.built);
            n.putLong("until", t.until);
            n.putString("name", t.name);
            n.putDouble("health", t.health);
            list.add(n);
        }
        all.put("territories", list);
        all.putLongArray("barren", state.barren.stream().mapToLong(Long::longValue).toArray());
        return all;
    }

    static void read(WorldState state, NbtCompound all) {
        NbtList list = all.getList("territories", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound n = list.getCompound(i);
            Kind kind = Kind.of(n.getString("kind"));
            if (kind == null) {
                continue;
            }
            Territory t = new Territory();
            t.cell = n.getLong("cell");
            t.x = n.getInt("x");
            t.y = n.getInt("y");
            t.z = n.getInt("z");
            t.kind = kind;
            t.stage = Math.max(0, Math.min(2, n.getInt("stage")));
            t.pack = n.getInt("pack");
            t.age = n.getInt("age");
            t.leaderless = n.getBoolean("leaderless");
            t.built = n.getBoolean("built");
            t.until = n.getLong("until");
            t.name = n.getString("name");
            t.health = n.contains("health") ? n.getDouble("health") : 1;
            state.territories.put(t.cell, t);
        }
        for (long cell : all.getLongArray("barren")) {
            state.barren.add(cell);
        }
    }

    /** For tests: one second of a shown territory with nobody near enough to put it away. */
    public static void tickForTest(ServerWorld world, WorldState state, Territory t) {
        ServerPlayerEntity nobody = null;
        second(world, state, t, java.util.Collections.singletonList(nobody));
    }

    /** For tests: who of a territory is in the world. */
    public static Set<UUID> living(Territory t) {
        Set<UUID> all = new HashSet<>(t.bodies);
        if (t.leaderBody != null) {
            all.add(t.leaderBody);
        }
        return all;
    }
}
