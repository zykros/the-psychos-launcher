package zavi.skillextras.test;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import zavi.skillextras.AuraVisual;
import zavi.skillextras.Config;
import zavi.skillextras.Pressure;

import java.util.List;

/**
 * Tests that run inside a real (headless) Minecraft server, without
 * Tensura: they cover the parts of Aura Pressure that are plain Minecraft
 * (the slowing, the look, the sums). A pig stands in for the slime.
 */
public class SkillExtrasTests implements FabricGameTest {
    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new GameTestAssertException(what);
        }
    }

    private static void floor(GameTestHelper ctx) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                ctx.setBlock(x, 1, z, Blocks.STONE);
            }
        }
    }

    private static <T extends LivingEntity> T still(GameTestHelper ctx, EntityType<T> type, int x, int z) {
        T mob = ctx.spawn(type, new BlockPos(x, 2, z));
        if (mob instanceof net.minecraft.world.entity.Mob m) {
            m.setNoAi(true);
        }
        return mob;
    }

    private static double speed(LivingEntity e) {
        return e.getAttributeValue(Attributes.MOVEMENT_SPEED);
    }

    private static List<Entity> pictures(GameTestHelper ctx) {
        ServerLevel world = ctx.getLevel();
        AABB area = new AABB(ctx.absolutePos(BlockPos.ZERO)).inflate(40);
        return world.getEntitiesOfClass(Entity.class, area, e -> e instanceof Display.ItemDisplay && e.getTags().contains("tensura_skill_extras_aura"));
    }

    /** The settings' sums: an aura grows, slows and costs more the longer it is held, and stops at its limits. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void sums(GameTestHelper ctx) {
        Config c = new Config();
        check(c.radiusAfter(0) == 3.0, "starts at 3 blocks, was " + c.radiusAfter(0));
        check(Math.abs(c.radiusAfter(300) - 7.5) < 1e-9, "half grown after 15 seconds, was " + c.radiusAfter(300));
        check(c.radiusAfter(600) == 12.0 && c.radiusAfter(5000) == 12.0, "full size at 30 seconds and no bigger after");
        check(c.slowAfter(0) == 0 && Math.abs(c.slowAfter(150) - 0.5) < 1e-9, "half speed after 7.5 seconds, was " + c.slowAfter(150));
        check(c.slowAfter(300) == 1.0 && c.slowAfter(9999) == 1.0, "stopped at 15 seconds");
        check(c.costAfter(0) == 10.0, "10 aura a second at the start, was " + c.costAfter(0));
        check(Math.abs(c.costAfter(300) - 20) < 1e-9, "20 half grown, was " + c.costAfter(300));
        check(c.costAfter(600) == 30.0 && c.costAfter(9000) == 30.0, "30 at full size and no more after, was " + c.costAfter(600));
        Config odd = new Config();
        odd.pressureStartRadius = -5;
        odd.pressureMaxRadius = 1000;
        odd.pressureGrowSeconds = 0;
        odd.auraRegenPercent = Double.NaN;
        odd = tidy(odd);
        check(odd.pressureStartRadius == 1 && odd.pressureMaxRadius == 64 && odd.pressureGrowSeconds == 0.5 && odd.auraRegenPercent == 0,
                "hand-edited nonsense is brought back within limits");
        check(odd.configVersion == 2, "and the file is marked as the current version");
        // A file written by 1.0.0 (no version in it): the old, faster pace gives way to the new one; other choices are kept.
        Config old = read("{\"pressureGrowSeconds\": 10.0, \"pressureStopSeconds\": 8.0, \"pressureMaxRadius\": 20.0, \"auraRegenBonus\": 1.0}");
        check(old.pressureGrowSeconds == 30.0 && old.pressureStopSeconds == 15.0, "a 1.0.0 file gets the slower pace: " + old.pressureGrowSeconds + ", " + old.pressureStopSeconds);
        check(old.pressureMaxRadius == 20.0, "and keeps what else was set: " + old.pressureMaxRadius);
        // A file from this version keeps the pace its owner chose.
        Config mine = read("{\"configVersion\": 2, \"pressureGrowSeconds\": 12.0}");
        check(mine.pressureGrowSeconds == 12.0, "a current file keeps its own pace: " + mine.pressureGrowSeconds);
        ctx.succeed();
    }

    private static Config read(String json) {
        try {
            java.nio.file.Path file = java.nio.file.Files.createTempFile("skillextras", ".json");
            java.nio.file.Files.writeString(file, json);
            Config read = Config.load(file);
            java.nio.file.Files.deleteIfExists(file);
            return read;
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("could not read settings back: " + e);
        }
    }

    private static Config tidy(Config c) {
        // Config.load tidies what it reads; go through a file as the server does.
        try {
            java.nio.file.Path file = java.nio.file.Files.createTempFile("skillextras", ".json");
            java.nio.file.Files.writeString(file, new com.google.gson.GsonBuilder().serializeSpecialFloatingPointValues().create().toJson(c));
            Config read = Config.load(file);
            java.nio.file.Files.deleteIfExists(file);
            return read;
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("could not read settings back: " + e);
        }
    }

    /** Everything alive within reach but the user is slowed by as much as asked, players too; a full pressure stops them. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void pressureSlowsThenStops(GameTestHelper ctx) {
        floor(ctx);
        Pig user = still(ctx, EntityType.PIG, 4, 4);
        Zombie near = still(ctx, EntityType.ZOMBIE, 2, 4);
        Zombie far = still(ctx, EntityType.ZOMBIE, 7, 7);
        ServerPlayer player = FakePlayer.get(ctx.getLevel(), new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-00000000a001"), "Pressed"));
        Vec3 beside = user.position().add(1, 0, 0);
        player.setPos(beside.x, beside.y, beside.z);
        ctx.getLevel().addFreshEntity(player);
        double zombieSpeed = speed(near), playerSpeed = speed(player), userSpeed = speed(user);
        double zombieJump = near.getAttributeValue(Attributes.JUMP_STRENGTH);

        List<LivingEntity> pressed = Pressure.apply(user, 3.0, 0.5);
        check(pressed.contains(near) && pressed.contains(player), "the zombie and the player beside the user are pressed: " + pressed);
        check(!pressed.contains(user), "the user is not pressed by their own aura");
        check(!pressed.contains(far), "a zombie outside the aura is not pressed");
        check(Math.abs(speed(near) - zombieSpeed * 0.5) < 1e-6, "zombie at half speed, was " + speed(near) + " of " + zombieSpeed);
        check(Math.abs(speed(player) - playerSpeed * 0.5) < 1e-6, "player at half speed, was " + speed(player) + " of " + playerSpeed);
        check(speed(user) == userSpeed && speed(far) == zombieSpeed, "the user and the far zombie keep their speed");
        check(Pressure.slowOf(near) == 0.5 && Pressure.slowOf(far) == 0, "slowOf reports it");

        // A second, lighter aura over the same zombie in the same tick does not lighten the first.
        Pig other = still(ctx, EntityType.PIG, 2, 5);
        Pressure.apply(other, 3.0, 0.2);
        check(Math.abs(speed(near) - zombieSpeed * 0.5) < 1e-6, "the heavier of two auras counts, was " + speed(near));

        ctx.runAfterDelay(1, () -> {
            near.setDeltaMovement(0.4, 0, 0.4);
            Pressure.apply(user, 3.0, 1.0);
            check(speed(near) == 0 && speed(player) == 0, "a full pressure leaves no speed: zombie " + speed(near) + ", player " + speed(player));
            check(near.getAttributeValue(Attributes.JUMP_STRENGTH) == 0 && player.getAttributeValue(Attributes.JUMP_STRENGTH) == 0, "and no jump");
            check(near.getDeltaMovement().x == 0 && near.getDeltaMovement().z == 0, "a mob already moving is stopped: " + near.getDeltaMovement());
        });
        // Not renewed: a few ticks later everyone has their own speed back.
        ctx.runAfterDelay(8, () -> {
            check(speed(near) == zombieSpeed, "zombie's speed is back, was " + speed(near));
            check(speed(player) == playerSpeed, "player's speed is back, was " + speed(player));
            check(near.getAttributeValue(Attributes.JUMP_STRENGTH) == zombieJump, "and its jump");
            check(Pressure.slowOf(near) == 0, "nothing is held any more");
            check(near.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(Pressure.MODIFIER) == null, "the modifier is gone");
            player.discard();
            ctx.succeed();
        });
    }

    /** A creature that dies or leaves while pressed is forgotten, and one that walks out of reach is let go. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void pressureLetsGo(GameTestHelper ctx) {
        floor(ctx);
        Pig user = still(ctx, EntityType.PIG, 4, 4);
        Zombie walker = still(ctx, EntityType.ZOMBIE, 3, 4);
        Zombie doomed = still(ctx, EntityType.ZOMBIE, 5, 4);
        double own = speed(walker);
        Pressure.apply(user, 2.0, 1.0);
        check(speed(walker) == 0 && speed(doomed) == 0, "both held");
        doomed.discard();
        Vec3 away = user.position().add(-3.5, 0, 0);
        walker.setPos(away.x, away.y, away.z);
        for (int t = 1; t <= 6; t++) {
            ctx.runAfterDelay(t, () -> Pressure.apply(user, 2.0, 1.0)); // the aura is still held, but the walker is outside it
        }
        ctx.runAfterDelay(7, () -> {
            check(speed(walker) == own, "out of reach, its speed is back: " + speed(walker));
            check(Pressure.slowOf(doomed) == 0, "the removed zombie is forgotten");
            ctx.succeed();
        });
    }

    /** The aura is two pictures that follow the user, grow with the aura and go when it stops being shown. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void auraShowsGrowsAndGoes(GameTestHelper ctx) {
        floor(ctx);
        Pig user = still(ctx, EntityType.PIG, 4, 4);
        check(pictures(ctx).isEmpty(), "no aura to begin with");
        AuraVisual.show(user, 3.0);
        List<Entity> made = pictures(ctx);
        check(made.size() == 2, "a flame and a ring, found " + made.size());
        check(AuraVisual.showing(user.getUUID()) && AuraVisual.radiusOf(user.getUUID()) == 3f, "showing at 3 blocks");
        Entity flame = made.stream().filter(e -> scale(e)[1] > scale(e)[0]).findFirst().orElseThrow(() -> new GameTestAssertException("no tall flame among the pictures"));
        Entity ring = made.stream().filter(e -> e != flame).findFirst().orElseThrow();
        check(Math.abs(scale(flame)[0] - 3 * AuraVisual.FLAME_WIDTH) < 1e-4 && Math.abs(scale(flame)[1] - 3 * AuraVisual.FLAME_HEIGHT) < 1e-4, "flame is sized by the reach, taller than wide: " + scale(flame)[0] + " x " + scale(flame)[1]);
        check(scale(ring)[0] == 6f && scale(ring)[1] == 6f, "ring is as wide as the aura: " + scale(ring)[0]);
        check(Math.abs(ring.getY() - user.getY()) < 0.2, "ring lies at the user's feet");
        check(flame.getY() > user.getY() + 2, "flame stands up from the ground");
        check(item(flame).contains("aura_flame") && item(ring).contains("aura_ring"), "they show the mod's pictures: " + item(flame) + ", " + item(ring));

        for (int t = 1; t <= 10; t++) {
            int tick = t;
            ctx.runAfterDelay(t, () -> {
                if (tick == 5) {
                    Vec3 moved = user.position().add(1.5, 0, 0);
                    user.setPos(moved.x, moved.y, moved.z);
                }
                AuraVisual.show(user, 3.0 + tick * 0.5);
            });
        }
        ctx.runAfterDelay(11, () -> {
            check(pictures(ctx).size() == 2, "still one flame and one ring, found " + pictures(ctx).size());
            check(scale(flame)[0] > 12f, "the flame has grown: " + scale(flame)[0]);
            check(scale(ring)[0] > 12f, "the ring has grown: " + scale(ring)[0]);
            check(Math.abs(ring.getX() - user.getX()) < 1e-6 && Math.abs(flame.getX() - user.getX()) < 1e-6, "both followed the user");
        });
        // Not shown any more: gone within a few ticks.
        ctx.runAfterDelay(18, () -> {
            check(pictures(ctx).isEmpty(), "the aura is gone, found " + pictures(ctx).size());
            check(!AuraVisual.showing(user.getUUID()), "and no longer counted as showing");
            AuraVisual.show(user, 4.0);
            check(pictures(ctx).size() == 2, "it can be shown again");
            AuraVisual.hide(user.getUUID());
            check(pictures(ctx).isEmpty(), "and hidden at once");
            ctx.succeed();
        });
    }

    private static float[] scale(Entity display) {
        CompoundTag nbt = display.saveWithoutId(new CompoundTag());
        var list = nbt.getCompound("transformation").getList("scale", 5);
        return new float[] {list.getFloat(0), list.getFloat(1), list.getFloat(2)};
    }

    private static String item(Entity display) {
        return display.saveWithoutId(new CompoundTag()).getCompound("item").getString("id");
    }
}
