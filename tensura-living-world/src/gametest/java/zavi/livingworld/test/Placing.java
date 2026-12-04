package zavi.livingworld.test;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import zavi.livingworld.Faction;
import zavi.livingworld.FolkEntity;
import zavi.livingworld.LivingWorld;
import zavi.livingworld.Places;
import zavi.livingworld.RaiderEntity;
import zavi.livingworld.WorldState;
import zavi.livingworld.Worldgen;

import java.util.List;

/** Raises each place in the test server's overworld with the game's own /place command, and looks at what stands there. */
final class Placing {
    private Placing() {}

    static WorldState roundTrip(WorldState state, MinecraftServer server) {
        NbtCompound nbt = state.writeNbt(new NbtCompound(), server.getRegistryManager());
        return WorldState.readForTest(nbt, server.getRegistryManager());
    }

    private static boolean run(MinecraftServer server, ServerWorld world, String name, int x, int z, String[] why) {
        try {
            for (int dx = -6; dx <= 6; dx++) {   // /place only builds in loaded chunks
                for (int dz = -6; dz <= 6; dz++) {
                    world.getChunk((x >> 4) + dx, (z >> 4) + dz);
                }
            }
            return server.getCommandManager().getDispatcher().execute("place structure living_world:" + name + " " + x + " 80 " + z, server.getCommandSource().withWorld(world).withSilent()) > 0;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) {
            why[0] = e.getMessage();
            return false;
        }
    }

    /** Where a place was raised (its middle, at y 0), or null with the reason in why. */
    private static BlockPos raise(MinecraftServer server, ServerWorld world, String name, int z, String[] why) {
        for (int n = 0; n < 40; n++) {   // a place refuses water and broken ground: try along a line until one agrees
            int x = 3000 + n * 240;
            if (run(server, world, name, x, z, why)) {
                return new BlockPos((x >> 4 << 4) + 8, 0, (z >> 4 << 4) + 8);
            }
        }
        return null;
    }

    /**
     * A place as world generation records it (the /place command builds one without recording it): its start is worked
     * out and written into its chunks, nothing is built. Returns its middle at y 0, or null if no spot would do.
     */
    static BlockPos recorded(ServerWorld world, String name, int z) {
        var structure = world.getRegistryManager().get(net.minecraft.registry.RegistryKeys.STRUCTURE).get(zavi.livingworld.LivingWorld.id(name));
        var generator = world.getChunkManager().getChunkGenerator();
        for (int n = 0; n < 40 && structure != null; n++) {
            net.minecraft.util.math.ChunkPos at = new net.minecraft.util.math.ChunkPos((3000 + n * 240) >> 4, z >> 4);
            var start = structure.createStructureStart(world.getRegistryManager(), generator, generator.getBiomeSource(), world.getChunkManager().getNoiseConfig(),
                    world.getStructureTemplateManager(), world.getSeed(), at, 0, world, biome -> true);
            if (!start.hasChildren()) {
                continue;
            }
            world.getChunk(at.x, at.z).setStructureStart(structure, start);
            var box = start.getBoundingBox();
            for (int cx = box.getMinX() >> 4; cx <= box.getMaxX() >> 4; cx++) {
                for (int cz = box.getMinZ() >> 4; cz <= box.getMaxZ() >> 4; cz++) {
                    world.getChunk(cx, cz).addStructureReference(structure, at.toLong());
                }
            }
            return new BlockPos(at.getCenterX(), 0, at.getCenterZ());
        }
        return null;
    }

    private static int count(ServerWorld world, Box box, Block block) {
        int n = 0;
        for (BlockPos p : BlockPos.iterate((int) box.minX, (int) box.minY, (int) box.minZ, (int) box.maxX, (int) box.maxY, (int) box.maxZ)) {
            if (world.getBlockState(p).isOf(block)) {
                n++;
            }
        }
        return n;
    }

    private static long folk(List<FolkEntity> all, FolkEntity.Job job) {
        return all.stream().filter(f -> f.job() == job).count();
    }

    /** Null if all is well, else what is wrong. */
    static String all(MinecraftServer server, ServerWorld world) {
        String[] why = {""};
        int sea = world.getBottomY() + 10;   // (the test server's overworld is flat and low: look from the bottom up)
        // The capital of the Stormwood Federation.
        BlockPos at = raise(server, world, "stormwood_capital", 3000, why);
        if (at == null) {
            return "no capital could be raised in forty tries (" + why[0] + ")";
        }
        int h = Worldgen.Capital.HALF;
        Box box = new Box(at.getX() - h, sea - 10, at.getZ() - h, at.getX() + h, 250, at.getZ() + h);
        List<FolkEntity> people = world.getEntitiesByClass(FolkEntity.class, box, f -> true);
        if (people.size() != 25) {
            return "the capital should have 25 people, not " + people.size() + " (at " + at + ", sea " + sea + ", middle column: "
                    + world.getBlockState(new BlockPos(at.getX(), world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, at.getX(), at.getZ()) - 1, at.getZ())) + " at "
                    + world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, at.getX(), at.getZ()) + ", any entities: "
                    + world.getEntitiesByClass(net.minecraft.entity.Entity.class, box.expand(40, 400, 40), e -> true).size() + ")";
        }
        if (folk(people, FolkEntity.Job.LEADER) != 1 || people.stream().noneMatch(f -> f.getType() == LivingWorld.LEADER && f.faction() == Faction.FEDERATION)) {
            return "the capital should have one who speaks for the federation";
        }
        if (folk(people, FolkEntity.Job.GUARD) < 9 || folk(people, FolkEntity.Job.SMITH) != 1 || folk(people, FolkEntity.Job.MERCHANT) < 2 || folk(people, FolkEntity.Job.INNKEEPER) != 1) {
            return "the capital lacks its watch, smith, merchants or cook";
        }
        if (people.stream().anyMatch(f -> f.isTouchingWater())) {
            return "nobody in the capital should be standing in water";
        }
        if (count(world, box, LivingWorld.GUILD_BOARD) != 1 || count(world, box, Blocks.SEA_LANTERN) != 1 || count(world, box, Blocks.ANVIL) != 1) {
            return "the capital should have a guild board, the light in the statue, and an anvil";
        }
        if (count(world, box, Blocks.WHEAT) + count(world, box, Blocks.CARROTS) + count(world, box, Blocks.POTATOES) + count(world, box, Blocks.BEETROOTS) < 60) {
            return "the capital should have its fields";
        }
        // A town of Brightmoor, with the guild hall.
        at = raise(server, world, "brightmoor_town", 5000, why);
        if (at == null) {
            return "no town could be raised in forty tries (" + why[0] + ")";
        }
        h = Worldgen.Town.HALF;
        box = new Box(at.getX() - h, sea - 10, at.getZ() - h, at.getX() + h, 250, at.getZ() + h);
        people = world.getEntitiesByClass(FolkEntity.class, box, f -> true);
        if (folk(people, FolkEntity.Job.CLERK) != 1 || folk(people, FolkEntity.Job.ADVENTURER) != 5 || folk(people, FolkEntity.Job.LEADER) != 1) {
            return "a town should have a guild clerk, five adventurers and the guild's master, not " + folk(people, FolkEntity.Job.CLERK) + ", "
                    + folk(people, FolkEntity.Job.ADVENTURER) + " and " + folk(people, FolkEntity.Job.LEADER);
        }
        if (folk(people, FolkEntity.Job.GUARD) != 8 || folk(people, FolkEntity.Job.MERCHANT) != 3) {
            return "a town should have eight guards and three stallholders, not " + folk(people, FolkEntity.Job.GUARD) + " and " + folk(people, FolkEntity.Job.MERCHANT);
        }
        if (count(world, box, LivingWorld.GUILD_BOARD) != 5) {
            return "a town should have five guild boards (four in the hall, one in the square), not " + count(world, box, LivingWorld.GUILD_BOARD);
        }
        int chests = 0;
        for (BlockPos p : BlockPos.iterate(at.getX() - h, sea - 10, at.getZ() - h, at.getX() + h, 200, at.getZ() + h)) {
            if (world.getBlockEntity(p) instanceof ChestBlockEntity) {
                chests++;
            }
        }
        if (chests < 5) {
            return "a town should have its chests, not " + chests;
        }
        // Ironhold: a gate on the surface, a hall far below, and the king at its far end.
        // (The test server's overworld is flat and only four blocks deep, so the game cannot dig it here: it is built outright, up in the air.)
        Worldgen.raise(world, "hold", 7008, -20, 7008);
        at = new BlockPos(7008, 0, 7008);
        box = new Box(at.getX() - 40, world.getBottomY(), at.getZ() - 80, at.getX() + 40, 300, at.getZ() + 12);
        people = world.getEntitiesByClass(FolkEntity.class, box, f -> true);
        List<FolkEntity> kings = people.stream().filter(f -> f.look() == FolkEntity.Look.DWARF_KING).toList();
        if (kings.size() != 1 || kings.get(0).faction() != Faction.IRONHOLD) {
            return "Ironhold should have one king, not " + kings.size();
        }
        final int gateZ = at.getZ();
        List<FolkEntity> gate = people.stream().filter(f -> f.job() == FolkEntity.Job.GUARD && f.getZ() > gateZ).toList();
        if (gate.size() != 2) {
            return "two guards should stand at Ironhold's gate, not " + gate.size();
        }
        double down = gate.get(0).getY() - kings.get(0).getY();
        if (down < Worldgen.Hold.DEPTH - 4 || down > Worldgen.Hold.DEPTH + 4) {
            return "the king's hall should lie about " + Worldgen.Hold.DEPTH + " blocks under the gate, not " + down;
        }
        if (folk(people, FolkEntity.Job.SMITH) != 3 || folk(people, FolkEntity.Job.GUARD) != 8) {
            return "Ironhold should have three smiths and eight guards, not " + folk(people, FolkEntity.Job.SMITH) + " and " + folk(people, FolkEntity.Job.GUARD);
        }
        // The stair can be walked: from the gate's floor every step down is air to stand in over something solid.
        BlockPos step = BlockPos.ofFloored(at.getX(), gate.get(0).getY(), at.getZ() + 3);
        for (int i = 1; i <= Worldgen.Hold.DEPTH; i++) {
            BlockPos p = step.add(0, -i, -i);
            if (!world.getBlockState(p).isAir() || !world.getBlockState(p.up()).isAir() || world.getBlockState(p.down()).isAir()) {
                return "Ironhold's stair is blocked or broken at step " + i + " (" + world.getBlockState(p) + " over " + world.getBlockState(p.down()) + ")";
            }
        }
        // A war camp of the Horde.
        at = raise(server, world, "war_camp", 9000, why);
        if (at == null) {
            return "no war camp could be raised in forty tries (" + why[0] + ")";
        }
        h = Worldgen.Camp.HALF;
        box = new Box(at.getX() - h, sea - 10, at.getZ() - h, at.getX() + h, 250, at.getZ() + h);
        List<RaiderEntity> raiders = world.getEntitiesByClass(RaiderEntity.class, box, r -> true);
        long chiefs = raiders.stream().filter(r -> r.kind() == RaiderEntity.Kind.CHIEF).count();
        if (chiefs != 1 || raiders.size() != 8) {
            return "a war camp should have a chief and seven raiders, not " + chiefs + " and " + (raiders.size() - chiefs);
        }
        if (count(world, box, LivingWorld.WAR_DRUM) != 1) {
            return "a war camp should have one war drum";
        }
        BlockPos drum = null;
        for (BlockPos p : BlockPos.iterate(at.getX(), sea - 10, at.getZ(), at.getX(), 250, at.getZ())) {
            if (world.getBlockState(p).isOf(LivingWorld.WAR_DRUM)) {
                drum = p.toImmutable();
            }
        }
        if (drum == null) {
            return "the drum should stand in the middle of the camp";
        }
        final long key = drum.asLong();
        if (raiders.stream().anyMatch(r -> r.camp() != key)) {
            return "every raider of a camp should belong to its drum";
        }
        // A camp by the wayside.
        at = raise(server, world, "wayside_camp", 11000, why);
        if (at == null) {
            return "no wayside camp could be raised in forty tries (" + why[0] + ")";
        }
        h = Worldgen.Wayside.HALF;
        box = new Box(at.getX() - h, sea - 10, at.getZ() - h, at.getX() + h, 250, at.getZ() + h);
        people = world.getEntitiesByClass(FolkEntity.class, box, f -> true);
        if (people.size() < 2 || people.size() > 3 || count(world, box, Blocks.CAMPFIRE) != 1) {
            return "a wayside camp should have a fire and two or three travellers, not " + people.size();
        }
        // The seats of the four nations of 1.1.0.
        String wrong = seat(server, world, "valemont_citadel", 13000, Places.Citadel.HALF, Places.Citadel.PEOPLE, FolkEntity.Look.VALE_KING, Faction.VALEMONT, 8, sea, why);
        if (wrong != null) {
            return wrong;
        }
        wrong = seat(server, world, "solenne_cathedral", 15000, Places.Cathedral.HALF, Places.Cathedral.PEOPLE, FolkEntity.Look.PONTIFF, Faction.SOLENNE, 8, sea, why);
        if (wrong != null) {
            return wrong;
        }
        box = last;
        if (count(world, box, Blocks.BELL) != 2) {
            return "the cathedral should have a bell in each of its two towers, not " + count(world, box, Blocks.BELL);
        }
        if (world.getEntitiesByClass(FolkEntity.class, box, f -> f.job() == FolkEntity.Job.HEALER).size() != 2) {
            return "the cathedral's hospice should have two healers";
        }
        wrong = seat(server, world, "evergrove", 17000, Places.Grove.HALF, Places.Grove.PEOPLE, FolkEntity.Look.ELF_EMPEROR, Faction.EVERGROVE, 6, sea, why);
        if (wrong != null) {
            return wrong;
        }
        box = last;
        FolkEntity emperor = world.getEntitiesByClass(FolkEntity.class, box, f -> f.look() == FolkEntity.Look.ELF_EMPEROR).get(0);
        double ground = world.getEntitiesByClass(FolkEntity.class, box, f -> true).stream().mapToDouble(f -> f.getY()).min().orElse(0);
        if (Math.abs(emperor.getY() - ground - Places.Grove.FLET) > 1.5) {
            return "the emperor should stand on his flet " + Places.Grove.FLET + " blocks up the great tree, not " + (emperor.getY() - ground);
        }
        // The stair round the trunk can be climbed: every step is a slab with room over it, half a block above the last.
        BlockPos foot = BlockPos.ofFloored(lastAt.getX(), ground, lastAt.getZ());
        for (int i = 0; i < 20; i++) {
            BlockPos p = foot.add(Places.Grove.RING[i][0], i / 2, Places.Grove.RING[i][1]);
            if (!(world.getBlockState(p).getBlock() instanceof net.minecraft.block.SlabBlock) || !world.getBlockState(p.up()).isAir() || !world.getBlockState(p.up(2)).isAir()) {
                return "the great tree's stair is broken at step " + i + " (" + world.getBlockState(p) + " under " + world.getBlockState(p.up()) + ")";
            }
        }
        if (!world.getBlockState(BlockPos.ofFloored(emperor.getX(), emperor.getY() - 0.5, emperor.getZ())).isOf(Blocks.BIRCH_PLANKS)) {
            return "the emperor should have a floor under him";
        }
        wrong = seat(server, world, "fangmarch_den", 19000, Places.Den.HALF, Places.Den.PEOPLE, FolkEntity.Look.BEAST_KING, Faction.FANGMARCH, 8, sea, why);
        if (wrong != null) {
            return wrong;
        }
        if (count(world, last, Blocks.CAMPFIRE) < 7 || count(world, last, Blocks.SAND) < 100) {
            return "the den should have its fires and its ring of sand";
        }
        return null;
    }

    private static Box last;
    private static BlockPos lastAt;

    /** One of the 1.1.0 seats: raised, with its people, one head of the right nation, its watch, shops and a guild board. */
    private static String seat(MinecraftServer server, ServerWorld world, String name, int z, int half, int count, FolkEntity.Look head, Faction nation, int watch, int sea, String[] why) {
        BlockPos at = raise(server, world, name, z, why);
        if (at == null) {
            return "no " + name + " could be raised in forty tries (" + why[0] + ")";
        }
        Box box = new Box(at.getX() - half, sea - 14, at.getZ() - half, at.getX() + half, 250, at.getZ() + half);
        last = box;
        lastAt = at;
        List<FolkEntity> people = world.getEntitiesByClass(FolkEntity.class, box, f -> true);
        if (people.size() != count) {
            return name + " should have " + count + " people, not " + people.size();
        }
        List<FolkEntity> heads = people.stream().filter(f -> f.job() == FolkEntity.Job.LEADER).toList();
        if (heads.size() != 1 || heads.get(0).look() != head || heads.get(0).faction() != nation || heads.get(0).getType() != LivingWorld.LEADER) {
            return name + " should have one head, a " + head + " of " + nation;
        }
        if (people.stream().anyMatch(f -> f.faction() != nation)) {
            return "everybody in " + name + " should be of " + nation;
        }
        if (folk(people, FolkEntity.Job.GUARD) != watch) {
            return name + " should have a watch of " + watch + ", not " + folk(people, FolkEntity.Job.GUARD);
        }
        if (folk(people, FolkEntity.Job.SMITH) != 1 || folk(people, FolkEntity.Job.MERCHANT) < 1 || folk(people, FolkEntity.Job.INNKEEPER) != 1) {
            return name + " should have a smith, a merchant and somebody who feeds travellers";
        }
        for (FolkEntity f : people) {
            if (f.isTouchingWater() || f.isInsideWall()) {
                return f.getName().getString() + " of " + name + " stands in water or in a wall, at " + f.getBlockPos().subtract(at);
            }
            if (f.job().sells() && f.getOffers().isEmpty()) {
                return f.getName().getString() + " of " + name + " has nothing to sell";
            }
        }
        if (count(world, box, LivingWorld.GUILD_BOARD) != 1) {
            return name + " should have one guild board, not " + count(world, box, LivingWorld.GUILD_BOARD);
        }
        return null;
    }
}
