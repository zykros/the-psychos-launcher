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
        // The Calamity Dragon's lair, with the dragon asleep in it; then every one of its moves, on a stand-in, beside a demon it must not touch.
        BlockPos lair = null;
        for (int n = 0; n < 12 && lair == null; n++) {
            int x = 1000 + n * 200, z = 5600;
            if (run(server, source, "place structure psycho_nether:calamity_lair " + x + " 64 " + z, why) == 1) {
                lair = new BlockPos((x >> 4 << 4) + 8, 0, (z >> 4 << 4) + 8);
            }
        }
        if (lair == null) {
            return "could not raise the Calamity Dragon's lair (" + why[0] + ")";
        }
        Box den = new Box(lair.getX() - 20, 0, lair.getZ() - 20, lair.getX() + 20, 256, lair.getZ() + 20);
        var calamities = nether.getEntitiesByClass(zavi.psychonether.CalamityEntity.class, den, d -> true);
        if (calamities.size() != 1) {
            return "the lair should hold one Calamity Dragon, not " + calamities.size();
        }
        var calamity = calamities.get(0);
        if (calamity.move() != zavi.psychonether.CalamityEntity.Move.REST || !calamity.landed()) {
            return "the Calamity Dragon should be asleep in its lair until somebody comes";
        }
        int bed = calamity.getBlockY(), hoard = 0;
        for (BlockPos p : BlockPos.iterate(lair.getX() - 12, bed - 2, lair.getZ() - 12, lair.getX() + 12, bed + 6, lair.getZ() + 12)) {
            hoard += nether.getBlockEntity(p) instanceof ChestBlockEntity ? 1 : 0;
        }
        if (hoard != 3 || !nether.getBlockState(calamity.getBlockPos().up(8)).isAir() || !nether.getBlockState(calamity.getBlockPos().add(10, 6, 0)).isAir()) {
            return "the lair should have three chests (" + hoard + ") and a dome of open air over the dragon";
        }
        var ender = net.minecraft.entity.boss.dragon.EnderDragonEntity.createEnderDragonAttributes().build();
        if (calamity.getMaxHealth() * zavi.psychonether.CalamityEntity.tough() < 8 * ender.getValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_MAX_HEALTH)
                || zavi.psychonether.CalamityEntity.DAMAGE < 3 * 10) {
            return "the Calamity Dragon should be many times the End's dragon";
        }
        float whole = calamity.getHealth();
        calamity.damage(nether.getDamageSources().magic(), 100000f);
        if (Math.abs(whole - calamity.getHealth() - calamity.getMaxHealth() * zavi.psychonether.CalamityEntity.HIT_CAP) > 0.01) {
            return "no one blow should take more than a set share of the Calamity Dragon's health, but a huge one took " + (whole - calamity.getHealth());
        }
        calamity.setHealth(calamity.getMaxHealth());
        DemonEntity bystander = PsychoNether.type(Rank.LESSER).create(nether);
        bystander.refreshPositionAndAngles(lair.getX() + 7.5, bed, lair.getZ() + 1.5, 0, 0);
        bystander.setAiDisabled(true);
        nether.spawnEntity(bystander);
        for (var move : new zavi.psychonether.CalamityEntity.Move[]{zavi.psychonether.CalamityEntity.Move.BITE, zavi.psychonether.CalamityEntity.Move.TAIL, zavi.psychonether.CalamityEntity.Move.GALE,
                zavi.psychonether.CalamityEntity.Move.BREATH, zavi.psychonether.CalamityEntity.Move.CRASH, zavi.psychonether.CalamityEntity.Move.STARFALL, zavi.psychonether.CalamityEntity.Move.BEAM}) {
            var victim = net.minecraft.entity.EntityType.IRON_GOLEM.create(nether);
            victim.refreshPositionAndAngles(lair.getX() + 7.5, bed, lair.getZ() + 0.5, 0, 0);
            victim.setAiDisabled(true);
            nether.spawnEntity(victim);
            boolean air = move == zavi.psychonether.CalamityEntity.Move.CRASH || move == zavi.psychonether.CalamityEntity.Move.STARFALL || move == zavi.psychonether.CalamityEntity.Move.BEAM;
            calamity.refreshPositionAndAngles(lair.getX() + 0.5 - (air ? 6 : 0), bed + (air ? 9 : 0), lair.getZ() + 0.5, -90f, 0f);
            calamity.setVelocity(net.minecraft.util.math.Vec3d.ZERO);
            calamity.hunt(victim);
            calamity.begin(air ? zavi.psychonether.CalamityEntity.Move.CIRCLE : zavi.psychonether.CalamityEntity.Move.GROUND);
            calamity.begin(move);
            float before = victim.getHealth();
            for (int t = 0; t < 220 && victim.getHealth() >= before; t++) {
                calamity.tickForTest();
                if (move == zavi.psychonether.CalamityEntity.Move.BREATH) {
                    zavi.psychonether.Bolts.tick(server);
                }
            }
            boolean hurt = victim.getHealth() < before;
            victim.discard();
            if (!hurt) {
                calamity.discard();
                bystander.discard();
                return "the Calamity Dragon's " + move + " should have hurt what it was set on";
            }
            if (calamity.getHealth() < calamity.getMaxHealth() * 0.99f) {
                return "the Calamity Dragon should not be hurt by its own " + move;
            }
        }
        boolean spared = bystander.getHealth() >= bystander.getMaxHealth();
        // Hurt past a third of its health it roars and comes on harder; past two thirds, harder still.
        calamity.hunt(bystander);   // (something for it to be awake for; a demon is never its prey, so it must fall asleep again)
        calamity.setHealth(calamity.getMaxHealth() * 0.6f);
        calamity.tickForTest();
        boolean second = calamity.phase() == 2 && calamity.move() == zavi.psychonether.CalamityEntity.Move.ROAR;
        calamity.setHealth(calamity.getMaxHealth() * 0.2f);
        calamity.tickForTest();
        boolean third = calamity.phase() == 3;
        calamity.discard();
        bystander.discard();
        zavi.psychonether.Bolts.clear(server);
        if (!spared) {
            return "nothing the Calamity Dragon does should hurt a demon";
        }
        if (!second || !third) {
            return "the Calamity Dragon should roar into a second phase and a third as it is hurt (" + second + ", " + third + ")";
        }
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
        // The plans castles are rolled from: whatever the seed, everything stays inside the walls and clear of everything else.
        java.util.Set<String> shapes0 = new java.util.HashSet<>();
        int chapels0 = 0, barracks0 = 0, dungeons0 = 0, ruins0 = 0;
        for (int colour = 0; colour < Rank.COLOURS.length; colour++) {
            for (long seed = 0; seed < 400; seed++) {
                var plan0 = new Worldgen.Castle.Plan(seed * 7919 + 13, colour);
                String what0 = "castle plan0 " + seed + " of colour " + colour;
                if (plan0.half < 18 || plan0.half > Worldgen.Castle.HALF || plan0.top + 6 > Worldgen.Castle.TOP || plan0.top < plan0.roof + 6) {
                    return what0 + " is the wrong size (half0 " + plan0.half + ", top " + plan0.top + ", roof " + plan0.roof + ")";
                }
                int inner0 = plan0.half - plan0.ts - 1;
                if (Math.abs(plan0.ox) + plan0.kx > inner0 || Math.abs(plan0.ox) + 7 > inner0 || plan0.kx < 6 || plan0.z1 - plan0.z0 < 11 || plan0.z1 > -3) {
                    return what0 + " has its keep or gate in the way of a tower (ox " + plan0.ox + ", kx " + plan0.kx + ", z " + plan0.z0 + ".." + plan0.z1 + ")";
                }
                for (int which : new int[]{plan0.side, -plan0.side}) {
                    if (which == plan0.side ? plan0.chapel : plan0.barracks) {
                        int[] h = plan0.yardHouse(which);
                        if (Math.max(Math.abs(h[0]), Math.abs(h[2])) > plan0.half - 3 || h[3] > plan0.half - plan0.ts - 2 || h[1] <= plan0.z1 || Math.abs((which > 0 ? h[0] : h[2]) - plan0.ox) < 5) {
                            return what0 + " has an outbuilding in the way of something";
                        }
                    }
                }
                shapes0.add(plan0.half + " " + plan0.rot + " " + plan0.ts + " " + plan0.ox + " " + plan0.kx + " " + plan0.z1 + " " + plan0.hall + " " + plan0.storeys + " " + plan0.crown);
                chapels0 += plan0.chapel ? 1 : 0;
                barracks0 += plan0.barracks ? 1 : 0;
                dungeons0 += plan0.dungeon ? 1 : 0;
                ruins0 += plan0.ruined ? 1 : 0;
            }
        }
        if (shapes0.size() < 1500 || chapels0 < 400 || barracks0 < 400 || dungeons0 < 1000 || ruins0 < 300 || ruins0 > 900) {
            return "2800 castle0 plans should be of well over a thousand shapes0, with chapels0, barracks0, dungeons0 and ruins0 among them, not "
                    + shapes0.size() + " shapes0, " + chapels0 + ", " + barracks0 + ", " + dungeons0 + " and " + ruins0;
        }
        // A castle0 for each of the seven colours, twice over: its master in the seat0 hall, its guards, nests and treasure, and its own stone.
        java.util.Set<net.minecraft.block.Block> daises = new java.util.HashSet<>();
        java.util.Set<String> made0 = new java.util.HashSet<>();
        for (int round0 = 0; round0 < 14; round0++) {
            int colour = round0 % 7;
            Rank lord0 = Rank.COLOURS[colour];
            String name0 = "castle_" + lord0.id.substring("primordial_".length());
            BlockPos castle0 = null;
            for (int n = 0; n < 12 && castle0 == null; n++) {
                int x = 1000 + n * 200, z = 4400 + round0 * 300;
                if (run(server, source, "place structure psycho_nether:" + name0 + " " + x + " 64 " + z, why) == 1) {
                    castle0 = new BlockPos((x >> 4 << 4) + 8, 0, (z >> 4 << 4) + 8);
                }
            }
            if (castle0 == null) {
                return "could not raise " + name0 + " (" + why[0] + ")";
            }
            var plan0 = Worldgen.Castle.last;
            String what0 = name0 + " (size " + plan0.half + ", turned " + plan0.rot + ", keep off by " + plan0.ox + (plan0.ruined ? ", a ruin" : "") + ")";
            made0.add(plan0.half + " " + plan0.rot + " " + plan0.ox + " " + plan0.kx + " " + plan0.z1 + " " + plan0.hall + " " + plan0.storeys + " " + plan0.crown);
            int half0 = plan0.half, cx0 = castle0.getX(), cz0 = castle0.getZ();
            Box grounds0 = new Box(cx0 - half0, 0, cz0 - half0, cx0 + half0 + 1, 256, cz0 + half0 + 1);
            var masters0 = nether.getEntitiesByClass(DemonEntity.class, grounds0, d -> d.rank == lord0);
            var all0 = nether.getEntitiesByClass(DemonEntity.class, grounds0, d -> true);
            if (masters0.size() != 1 || all0.size() != plan0.demons()) {
                return what0 + " should hold its Primordial and " + (plan0.demons() - 1) + " other demons, not " + masters0.size() + " and " + (all0.size() - masters0.size());
            }
            int feet0 = masters0.get(0).getBlockY();
            if (feet0 + Worldgen.Castle.TOP > nether.getBottomY() + nether.getLogicalHeight()) {
                return what0 + " should fit under the roof of the Nether, but stands at " + feet0;
            }
            java.util.function.BiFunction<int[], Integer, BlockPos> spot0 = (at, y) -> {
                int[] w = plan0.at(at[0], at[1]);
                return new BlockPos(cx0 + w[0], feet0 + y, cz0 + w[1]);
            };
            if (!masters0.get(0).getBlockPos().equals(spot0.apply(new int[]{plan0.ox, (plan0.z0 + plan0.z1) / 2}, 0)) || !all0.stream().allMatch(DemonEntity::isPersistent)) {
                return what0 + ": its master should stand in the middle of its hall, and none of its demons should ever wander off";
            }
            var seat0 = nether.getBlockState(spot0.apply(new int[]{plan0.ox, plan0.z0 + 2}, 1));
            if (!(seat0.getBlock() instanceof net.minecraft.block.StairsBlock)
                    || !nether.getBlockState(spot0.apply(new int[]{plan0.ox, plan0.z0 + 3}, 1)).isAir() || nether.getBlockState(spot0.apply(new int[]{plan0.ox, plan0.z0 + 1}, 1)).isAir()) {
                return what0 + " should have a seat0 at the head of its hall, its rear0 to the wall";
            }
            // The seat0 faces down the hall to the door, whichever way the castle0 is turned.
            var faces0 = seat0.get(net.minecraft.block.StairsBlock.FACING);
            int[] rear0 = plan0.at(0, -1);
            if (faces0.getOffsetX() != -rear0[0] || faces0.getOffsetZ() != -rear0[1]) {
                return what0 + ": the seat0 should face down the hall, not " + faces0;
            }
            var theme0 = Worldgen.Castle.theme(colour);
            net.minecraft.block.Block dais0 = nether.getBlockState(spot0.apply(new int[]{plan0.ox + 2, plan0.z0 + 2}, 0)).getBlock();
            if (dais0 != theme0.trim() || (round0 < 7 && !daises.add(dais0))) {
                return what0 + ": the dais0 should be of its own colour's stone, not " + dais0;
            }
            if (!nether.getBlockState(spot0.apply(new int[]{plan0.ox, half0}, 1)).isAir() || !nether.getBlockState(spot0.apply(new int[]{plan0.ox, plan0.z1}, 1)).isAir()
                    || !java.util.Arrays.asList(theme0.stone()).contains(nether.getBlockState(spot0.apply(new int[]{plan0.ox + 5, half0}, 1)).getBlock())) {
                return what0 + ": the side0 should stand, in its own stone, with the gate and the keep's door in line";
            }
            for (int y = 0; y <= plan0.treasury(); y++) {
                var step0 = nether.getBlockState(spot0.apply(new int[]{plan0.ox + plan0.kx - 1, plan0.z0 + 1}, y));
                int[] side0 = plan0.at(1, 0);
                if (!step0.isOf(Blocks.LADDER) || step0.get(net.minecraft.block.LadderBlock.FACING).getOffsetX() != -side0[0] || step0.get(net.minecraft.block.LadderBlock.FACING).getOffsetZ() != -side0[1]) {
                    return what0 + ": the ladder to the treasury should be whole and hang on the keep's side0 (wrong " + y + " up)";
                }
            }
            if (!nether.getBlockState(spot0.apply(new int[]{plan0.ox + plan0.kx - 1, plan0.z0 + 1}, plan0.treasury() + 1)).isAir()
                    || !(nether.getBlockEntity(spot0.apply(new int[]{plan0.ox, plan0.z0 + 2}, plan0.treasury() + 1)) instanceof ChestBlockEntity)) {
                return what0 + ": the ladder should come out in the treasury, by its chests";
            }
            if (plan0.dungeon && (!nether.getBlockState(spot0.apply(new int[]{plan0.ox - plan0.kx + 1, plan0.z0 + 1}, -7)).isOf(Blocks.LADDER)
                    || !nether.getBlockState(spot0.apply(new int[]{plan0.ox - plan0.kx + 2, plan0.z0 + 2}, -7)).isAir()
                    || !(nether.getBlockEntity(spot0.apply(new int[]{plan0.ox + 2, plan0.z0 + 6}, -6)) instanceof MobSpawnerBlockEntity))) {
                return what0 + " should have a dungeon under its hall, down a ladder";
            }
            spawners = 0;
            chests = 0;
            for (BlockPos p : BlockPos.iterate(cx0 - half0, feet0 - Worldgen.Castle.DEEP, cz0 - half0, cx0 + half0, feet0 + Worldgen.Castle.TOP, cz0 + half0)) {
                if (nether.getBlockEntity(p) instanceof MobSpawnerBlockEntity nest0) {
                    spawners++;
                    int serves0 = nest0.createNbt(nether.getRegistryManager()).getCompound("SpawnData").getCompound("entity").getInt("Faction");
                    if (serves0 != colour + 1) {
                        return what0 + " should breed demons of its own colour, but a spawner's are of faction " + serves0;
                    }
                } else if (nether.getBlockEntity(p) instanceof ChestBlockEntity) {
                    chests++;
                }
            }
            for (DemonEntity d : all0) {
                if (d.faction() != colour + 1 || (d.rank != lord0) != d.sworn() || (d.sworn() && !d.getName().getString().startsWith(Character.toUpperCase(name0.charAt(7)) + name0.substring(8) + " "))) {
                    return what0 + " should be held by its own colour's demons, but has " + d.getName().getString() + " of faction " + d.faction();
                }
            }
            if (spawners != plan0.spawners() || chests != plan0.chests()) {
                return what0 + " should have " + plan0.spawners() + " spawners and " + plan0.chests() + " chests, not " + spawners + " and " + chests;
            }
            all0.forEach(DemonEntity::discard);
        }
        if (made0.size() < 12) {
            return "fourteen castles should be of fourteen shapes0, or nearly, not " + made0.size();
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
