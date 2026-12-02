package zavi.psychonether.test;

import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import zavi.psychonether.DemonEntity;
import zavi.psychonether.PsychoNether;
import zavi.psychonether.Rank;
import zavi.psychonether.Worldgen;

/** Raises both buildings in the test server's Nether with the game's own /place command, and looks inside. */
final class NetherPlacing {
    private NetherPlacing() {}

    private static int run(MinecraftServer server, net.minecraft.server.command.ServerCommandSource source, String command, String[] why) {
        try {
            // /place only builds in loaded chunks: make the ones the building will touch.
            String[] words = command.split(" ");
            int cx = Integer.parseInt(words[3]) >> 4, cz = Integer.parseInt(words[5]) >> 4;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    source.getWorld().getChunk(cx + dx, cz + dz);
                }
            }
            return server.getCommandManager().getDispatcher().execute(command, source) > 0 ? 1 : -1;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) {
            why[0] = e.getMessage();
            return -1;
        }
    }

    /** Null if all is well, else what is wrong. */
    static String place(MinecraftServer server, ServerWorld nether) {
        int[] out = new int[1];
        String[] why = {""};
        var source = server.getCommandSource().withWorld(nether).withSilent();
        // /place wants its own floor found: try a few spots until the building agrees to stand.
        BlockPos tower = null, sanctum = null;
        for (int n = 0; n < 12 && (tower == null || sanctum == null); n++) {
            int x = 1000 + n * 160, z = 1000;
            if (tower == null) {
                out[0] = run(server, source, "place structure psycho_nether:demon_tower " + x + " 64 " + z, why);
                if (out[0] == 1) {
                    tower = new BlockPos((x >> 4 << 4) + 8, 0, (z >> 4 << 4) + 8);
                }
            }
            if (sanctum == null) {
                out[0] = run(server, source, "place structure psycho_nether:abyssal_sanctum " + x + " 64 " + (z + 400), why);
                if (out[0] == 1) {
                    sanctum = new BlockPos((x >> 4 << 4) + 8, 0, ((z + 400) >> 4 << 4) + 8);
                }
            }
        }
        if (tower == null || sanctum == null) {
            return "could not raise " + (tower == null ? "a tower" : "a sanctum") + " anywhere in twelve tries (" + why[0] + "; generator " + nether.getChunkManager().getChunkGenerator().getClass().getSimpleName() + ")";
        }
        // The tower: an Arch Demon on the roof, spawners and chests inside.
        Box around = new Box(tower.getX() - 9, 0, tower.getZ() - 9, tower.getX() + 9, 256, tower.getZ() + 9);
        var arch = nether.getEntitiesByClass(DemonEntity.class, around, d -> d.rank == Rank.ARCH);
        if (arch.size() != 1) {
            return "a tower should have one Arch Demon on its roof, not " + arch.size();
        }
        int roof = arch.get(0).getBlockY() - 1, base = roof - Worldgen.Tower.TOP;
        int spawners = 0, chests = 0;
        for (BlockPos p : BlockPos.iterate(tower.getX() - 8, base, tower.getZ() - 8, tower.getX() + 8, roof + 5, tower.getZ() + 8)) {
            if (nether.getBlockEntity(p) instanceof MobSpawnerBlockEntity) {
                spawners++;
            } else if (nether.getBlockEntity(p) instanceof ChestBlockEntity) {
                chests++;
            }
        }
        if (spawners != 3 || chests != 2) {
            return "a tower should have 3 spawners and 2 chests, not " + spawners + " and " + chests;
        }
        // Every step of the stair can be stood on, and the next is never more than one block up.
        int stood = 0;
        for (int h = 1; h <= Worldgen.Tower.TOP; h++) {
            double a = 2 * h * 0.18;
            BlockPos step = new BlockPos(tower.getX() + (int) Math.round(Math.cos(a) * 4.4), base + h, tower.getZ() + (int) Math.round(Math.sin(a) * 4.4));
            if (!nether.getBlockState(step).isAir() && nether.getBlockState(step.up()).isAir() && nether.getBlockState(step.up(2)).isAir()) {
                stood++;
            }
        }
        if (stood != Worldgen.Tower.TOP) {
            return "only " + stood + " of the tower's " + Worldgen.Tower.TOP + " stair steps can be stood on";
        }
        // The sanctum: the altar, the Abyss Knight, and a ladder all the way down.
        Box under = new Box(sanctum.getX() - 24, 0, sanctum.getZ() - 24, sanctum.getX() + 24, 256, sanctum.getZ() + 24);
        var knight = nether.getEntitiesByClass(DemonEntity.class, under, d -> d.rank == Rank.KNIGHT);
        if (knight.size() != 1) {
            return "a sanctum should have one Abyss Knight, not " + knight.size();
        }
        int feet = knight.get(0).getBlockY();
        if (!nether.getBlockState(new BlockPos(sanctum.getX(), feet + 1, sanctum.getZ())).isOf(PsychoNether.DEMON_ALTAR)) {
            return "the altar should stand in the middle of the sanctum";
        }
        int ladder = 0, top = feet;
        BlockPos.Mutable rung = new BlockPos.Mutable(sanctum.getX() - 15, feet, sanctum.getZ());
        while (nether.getBlockState(rung).isOf(Blocks.LADDER) && nether.getBlockState(rung.west()).isSolidBlock(nether, rung.west())) {
            ladder++;
            top = rung.getY();
            rung.move(0, 1, 0);
        }
        if (ladder != Worldgen.Sanctum.DEPTH) {
            return "the ladder should run " + Worldgen.Sanctum.DEPTH + " blocks from the sanctum's floor to the Nether's, not " + ladder;
        }
        if (!nether.getBlockState(new BlockPos(sanctum.getX() - 15, top + 1, sanctum.getZ())).isAir()) {
            return "the top of the ladder should come out into the open";
        }
        spawners = 0;
        chests = 0;
        for (BlockPos p : BlockPos.iterate(sanctum.getX() - 22, feet - 1, sanctum.getZ() - 22, sanctum.getX() + 22, feet + 10, sanctum.getZ() + 22)) {
            if (nether.getBlockEntity(p) instanceof MobSpawnerBlockEntity) {
                spawners++;
            } else if (nether.getBlockEntity(p) instanceof ChestBlockEntity) {
                chests++;
            }
        }
        if (spawners != 4 || chests != 7) {
            return "a sanctum should have 4 spawners and 7 chests, not " + spawners + " and " + chests;
        }
        arch.get(0).discard();
        knight.get(0).discard();
        return null;
    }
}
