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
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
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
        // A tower has as many floors as its cavern has room for: find its foot (the fire on the ground floor) to know how many.
        int roof = arch.get(0).getBlockY() - 1, base = roof;
        while (base > roof - 80 && !nether.getBlockState(new BlockPos(tower.getX(), base + 1, tower.getZ())).isOf(Blocks.SOUL_CAMPFIRE)) {
            base--;
        }
        int height = roof - base, floors = height / Worldgen.Tower.FLOOR;
        if (floors < 5 || floors > 10 || height % Worldgen.Tower.FLOOR != 0) {
            return "a tower should have five to ten whole floors, not a height of " + height;
        }
        int spawners = 0, chests = 0;
        for (BlockPos p : BlockPos.iterate(tower.getX() - 8, base, tower.getZ() - 8, tower.getX() + 8, roof + 5, tower.getZ() + 8)) {
            if (nether.getBlockEntity(p) instanceof MobSpawnerBlockEntity) {
                spawners++;
            } else if (nether.getBlockEntity(p) instanceof ChestBlockEntity) {
                chests++;
            }
        }
        if (spawners != floors / 2 + 1 || chests != (floors - 1) / 2) {
            return "a tower of " + floors + " floors should have " + (floors / 2 + 1) + " spawners and " + (floors - 1) / 2 + " chests, not " + spawners + " and " + chests;
        }
        // Every step of the stair can be stood on, and the next is never more than one block up.
        int stood = 0;
        for (int h = 1; h <= height; h++) {
            double a = 2 * h * 0.18;
            BlockPos step = new BlockPos(tower.getX() + (int) Math.round(Math.cos(a) * 4.4), base + h, tower.getZ() + (int) Math.round(Math.sin(a) * 4.4));
            if (!nether.getBlockState(step).isAir() && nether.getBlockState(step.up()).isAir() && nether.getBlockState(step.up(2)).isAir()) {
                stood++;
            }
        }
        if (stood != height) {
            return "only " + stood + " of the tower's " + height + " stair steps can be stood on";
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
        // The capital: its people, its smithy and its fountain; and a roost with its dragon.
        BlockPos capital = null, roost = null;
        for (int n = 0; n < 12 && (capital == null || roost == null); n++) {
            int x = 1000 + n * 200, z = 2000;
            if (capital == null && run(server, source, "place structure psycho_nether:infernal_capital " + x + " 64 " + z, why) == 1) {
                capital = new BlockPos((x >> 4 << 4) + 8, 0, (z >> 4 << 4) + 8);
            }
            if (roost == null && run(server, source, "place structure psycho_nether:dragon_roost " + x + " 64 " + (z + 400), why) == 1) {
                roost = new BlockPos((x >> 4 << 4) + 8, 0, ((z + 400) >> 4 << 4) + 8);
            }
        }
        if (capital == null || roost == null) {
            return "could not raise " + (capital == null ? "a capital" : "a roost") + " (" + why[0] + ")";
        }
        Box town = new Box(capital.getX() - 32, 0, capital.getZ() - 32, capital.getX() + 32, 256, capital.getZ() + 32);
        var people = nether.getEntitiesByClass(zavi.psychonether.CitizenEntity.class, town, c -> true);
        if (people.size() != 8) {
            return "the capital should have 8 citizens, not " + people.size();
        }
        int ground = people.get(0).getBlockY();
        boolean anvil = false, lava = nether.getBlockState(new BlockPos(capital.getX() + 1, ground, capital.getZ())).isOf(Blocks.LAVA);
        for (BlockPos p : BlockPos.iterate(capital.getX() + 8, ground, capital.getZ() - 11, capital.getX() + 18, ground, capital.getZ() - 5)) {
            anvil |= nether.getBlockState(p).isOf(Blocks.ANVIL);
        }
        if (!anvil || !lava) {
            return "the capital should have an anvil in its smithy (" + anvil + ") and lava in its fountain (" + lava + ")";
        }
        if (!nether.getBlockState(new BlockPos(capital.getX(), ground, capital.getZ() + 30)).isAir() || nether.getBlockState(new BlockPos(capital.getX() + 10, ground, capital.getZ() + 30)).isAir()) {
            return "the capital's wall should stand, with a gate in the middle of its south side";
        }
        var guards = nether.getEntitiesByClass(zavi.psychonether.GuardEntity.class, town, g -> true);
        if (guards.size() != 8) {
            return "the capital should have 8 guards, not " + guards.size();
        }
        if (!nether.getBlockState(new BlockPos(capital.getX() + 5, ground, capital.getZ() + 6)).isOf(PsychoNether.QUEST_BOARD)) {
            return "the quest board should stand by the fountain";
        }
        guards.forEach(g -> g.discard());
        people.forEach(c -> c.discard());
        var dragons = nether.getEntitiesByClass(zavi.psychonether.DragonEntity.class, new Box(roost.getX() - 24, 0, roost.getZ() - 24, roost.getX() + 24, 256, roost.getZ() + 24), d -> true);
        if (dragons.size() != 1) {
            return "a roost should have one dragon over it, not " + dragons.size();
        }
        dragons.get(0).discard();
        // A waystation: its two guards, its two shopkeepers and its quest board.
        BlockPos station = null;
        for (int n = 0; n < 12 && station == null; n++) {
            int x = 1000 + n * 200, z = 3200;
            if (run(server, source, "place structure psycho_nether:waystation " + x + " 64 " + z, why) == 1) {
                station = new BlockPos((x >> 4 << 4) + 8, 0, (z >> 4 << 4) + 8);
            }
        }
        if (station == null) {
            return "could not raise a waystation (" + why[0] + ")";
        }
        Box yard = new Box(station.getX() - 11, 0, station.getZ() - 11, station.getX() + 11, 256, station.getZ() + 11);
        var keepers = nether.getEntitiesByClass(zavi.psychonether.CitizenEntity.class, yard, c -> true);
        var watch = nether.getEntitiesByClass(zavi.psychonether.GuardEntity.class, yard, g -> true);
        if (keepers.size() != 2 || watch.size() != 2) {
            return "a waystation should have 2 shopkeepers and 2 guards, not " + keepers.size() + " and " + watch.size();
        }
        if (!nether.getBlockState(new BlockPos(station.getX() + 4, keepers.get(0).getBlockY(), station.getZ() + 3)).isOf(PsychoNether.QUEST_BOARD)) {
            return "a waystation should have a quest board";
        }
        keepers.forEach(c -> c.discard());
        watch.forEach(g -> g.discard());
        // A castle for each of the seven colours: its master in the throne hall, its guards, nests and treasure, and its own stone.
        java.util.Set<net.minecraft.block.Block> daises = new java.util.HashSet<>();
        for (int colour = 0; colour < Rank.COLOURS.length; colour++) {
            Rank lord = Rank.COLOURS[colour];
            String name = "castle_" + lord.id.substring("primordial_".length());
            BlockPos castle = null;
            for (int n = 0; n < 12 && castle == null; n++) {
                int x = 1000 + n * 200, z = 4400 + colour * 300;
                if (run(server, source, "place structure psycho_nether:" + name + " " + x + " 64 " + z, why) == 1) {
                    castle = new BlockPos((x >> 4 << 4) + 8, 0, (z >> 4 << 4) + 8);
                }
            }
            if (castle == null) {
                return "could not raise " + name + " (" + why[0] + ")";
            }
            int half = Worldgen.Castle.HALF;
            Box grounds = new Box(castle.getX() - half, 0, castle.getZ() - half, castle.getX() + half + 1, 256, castle.getZ() + half + 1);
            var masters = nether.getEntitiesByClass(DemonEntity.class, grounds, d -> d.rank == lord);
            var all = nether.getEntitiesByClass(DemonEntity.class, grounds, d -> true);
            if (masters.size() != 1 || all.size() != 7) {
                return name + " should hold its Primordial and six other demons, not " + masters.size() + " and " + (all.size() - masters.size());
            }
            int feet0 = masters.get(0).getBlockY();
            if (feet0 + Worldgen.Castle.TOP > nether.getBottomY() + nether.getLogicalHeight()) {
                return name + " should fit under the roof of the Nether, but stands at " + feet0;
            }
            if (Math.abs(masters.get(0).getBlockX() - castle.getX()) > 1 || !all.stream().allMatch(DemonEntity::isPersistent)) {
                return name + "'s master should stand in the middle of its hall, and none of its demons should ever wander off";
            }
            int throneZ = castle.getZ() - half + 5;
            if (!(nether.getBlockState(new BlockPos(castle.getX(), feet0 + 1, throneZ)).getBlock() instanceof net.minecraft.block.StairsBlock)) {
                return name + " should have a throne at the head of its hall";
            }
            var theme = Worldgen.Castle.theme(colour);
            net.minecraft.block.Block dais = nether.getBlockState(new BlockPos(castle.getX() + 2, feet0, throneZ)).getBlock();
            if (dais != theme.trim() || !daises.add(dais)) {
                return name + "'s dais should be of its own colour's stone, not " + dais;
            }
            if (!nether.getBlockState(new BlockPos(castle.getX(), feet0 + 1, castle.getZ() + half)).isAir()
                    || !java.util.Arrays.asList(theme.stone()).contains(nether.getBlockState(new BlockPos(castle.getX() + 12, feet0 + 2, castle.getZ() + half)).getBlock())) {
                return name + "'s wall should stand, in its own stone, with a gate in the middle of its south side";
            }
            for (int y = 0; y <= Worldgen.Castle.HALL; y++) {
                if (!nether.getBlockState(new BlockPos(castle.getX() + 8, feet0 + y, castle.getZ() - half + 4)).isOf(Blocks.LADDER)) {
                    return name + "'s ladder to the treasury should be whole (missing " + y + " up)";
                }
            }
            if (!nether.getBlockState(new BlockPos(castle.getX() + 8, feet0 + Worldgen.Castle.HALL + 1, castle.getZ() - half + 4)).isAir()) {
                return name + "'s ladder should come out in the treasury";
            }
            spawners = 0;
            chests = 0;
            for (BlockPos p : BlockPos.iterate(castle.getX() - half, feet0 - 1, castle.getZ() - half, castle.getX() + half, feet0 + Worldgen.Castle.TOP, castle.getZ() + half)) {
                if (nether.getBlockEntity(p) instanceof MobSpawnerBlockEntity) {
                    spawners++;
                } else if (nether.getBlockEntity(p) instanceof ChestBlockEntity) {
                    chests++;
                }
            }
            if (spawners != 3 || chests != 5) {
                return name + " should have 3 spawners and 5 chests, not " + spawners + " and " + chests;
            }
            all.forEach(DemonEntity::discard);
        }
        // A floating island, in a pocket of air cleared for it; and a lava fall that refuses where there is no ceiling to spring from.
        int ix = 1008, iy = 90, iz = 3608;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                nether.getChunk((ix >> 4) + dx, (iz >> 4) + dz);
            }
        }
        for (BlockPos p : BlockPos.iterate(ix - 14, iy - 22, iz - 14, ix + 14, iy + 10, iz + 14)) {
            nether.setBlockState(p, Blocks.AIR.getDefaultState(), 2);
        }
        try {
            if (server.getCommandManager().getDispatcher().execute("place feature psycho_nether:floating_island " + ix + " " + iy + " " + iz, source) <= 0) {
                return "an island should form in open air";
            }
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) {
            return "an island should form in open air: " + e.getMessage();
        }
        if (!nether.getBlockState(new BlockPos(ix, iy, iz)).isOpaque() || !nether.getBlockState(new BlockPos(ix, iy - 20, iz)).isAir() || !nether.getBlockState(new BlockPos(ix + 12, iy, iz)).isAir()) {
            return "the island should be solid at its heart and hang in the air";
        }
        return null;
    }
}
