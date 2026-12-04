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
        check(odd.configVersion == 4, "and the file is marked as the current version");
        // A file written by 1.0.0 (no version in it): the old, faster pace gives way to the new one; other choices are kept.
        Config old = read("{\"pressureGrowSeconds\": 10.0, \"pressureStopSeconds\": 8.0, \"pressureMaxRadius\": 20.0, \"auraRegenBonus\": 1.0}");
        check(old.pressureGrowSeconds == 30.0 && old.pressureStopSeconds == 15.0, "a 1.0.0 file gets the slower pace: " + old.pressureGrowSeconds + ", " + old.pressureStopSeconds);
        check(old.pressureMaxRadius == 20.0, "and keeps what else was set: " + old.pressureMaxRadius);
        // A file from this version keeps the pace its owner chose.
        Config mine = read("{\"configVersion\": 2, \"pressureGrowSeconds\": 12.0}");
        check(mine.livingArmor.armorPercent == 50 && mine.fortressArmor.savesWearersLife && mine.aegis.needWornMinutes == 30, "and gets the Living Armor's numbers, which it did not have");
        // A 1.3.0 file had the forms and skills as plain numbers under other names: they are replaced, not read as nothing.
        Config before = read("{\"configVersion\": 3, \"armorRange\": 7.0, \"livingArmor\": {\"wearerArmor\": 6.0, \"magiculeDrain\": 5.0, \"ownHealth\": 10.0}, \"reinforce\": {\"magiculeCost\": 5.0}}");
        check(before.livingArmor.armorPercent == 50 && before.livingArmor.magiculeDrainPercent == 0.3 && before.livingArmor.ownArmor == 12,
                "a 1.3.0 file gets the percentages: " + before.livingArmor.armorPercent + ", " + before.livingArmor.magiculeDrainPercent);
        check(before.reinforce.magiculeCostPercent == 0.1 && before.transfusion.amount == 5 && before.armorHitMultiplier == 1.5, "and the new skills and rules");
        check(before.armorRange == 7.0, "and keeps what else was set");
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

    // ---- the Living Armor's wearing (ArmorLink), without Tensura: a zombie or a second player wears it ----

    private static ServerPlayer person(GameTestHelper ctx, String name, int id, int x, int z) {
        ServerPlayer p = FakePlayer.get(ctx.getLevel(), new com.mojang.authlib.GameProfile(new java.util.UUID(0, 0xa700 + id), name));
        Vec3 at = Vec3.atBottomCenterOf(ctx.absolutePos(new BlockPos(x, 2, z)));
        p.setPos(at.x, at.y, at.z);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        zavi.skillextras.ArmorLink.unequip(p.getUUID(), zavi.skillextras.ArmorLink.End.LEFT);
        zavi.skillextras.ArmorLink.takeOff(p);
        p.setHealth(p.getMaxHealth());
        // In the world like a real player, or the game cannot move its view to somebody else.
        if (ctx.getLevel().getEntity(p.getUUID()) == null) {
            ctx.getLevel().addFreshEntity(p);
        }
        return p;
    }

    /** Puts the armour on for a test: free of the magicule cost the real game charges a Living Armor (these are not ones). */
    private static boolean wear(ServerPlayer armor, LivingEntity wearer, String form) {
        if (!zavi.skillextras.ArmorLink.equip(armor, wearer, form(form))) {
            return false;
        }
        zavi.skillextras.ArmorLink.linkOfArmor(armor.getUUID()).free = true;
        return true;
    }

    /** Gives a stand-in armour a body: what its wearer gets is a share of this. */
    private static void body(ServerPlayer armor, double armour, double toughness, double health, double attack, double knockback) {
        armor.getAttribute(Attributes.ARMOR).setBaseValue(armour);
        armor.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(toughness);
        armor.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        armor.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(attack);
        armor.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(knockback);
        armor.setHealth(armor.getMaxHealth());
    }

    private static boolean marked(LivingEntity wearer, net.minecraft.resources.ResourceLocation marker) {
        return wearer.getAttribute(Attributes.ARMOR).getModifier(marker) != null;
    }

    private static zavi.skillextras.ArmorLink.Form form(String id) {
        return zavi.skillextras.ArmorLink.Form.of(id, new Config().armorForms().get(id));
    }

    /** Worn, the armour rides unseen inside its wearer, who gets the form's good and bad; taken off, all of it is undone. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void armorIsWornAndTakenOff(GameTestHelper ctx) {
        floor(ctx);
        ServerPlayer armor = person(ctx, "Plate", 1, 3, 3);
        body(armor, 20, 8, 40, 1, 0.5);   // a Guardian's own body
        Zombie wearer = still(ctx, EntityType.ZOMBIE, 4, 4);
        double armour = wearer.getAttributeValue(Attributes.ARMOR), health = wearer.getMaxHealth(), speed = speed(wearer);
        double resist = wearer.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        check(wear(armor, wearer, "guardian_armor"), "the armour can be put on");
        check(zavi.skillextras.ArmorLink.worn(armor.getUUID()) && zavi.skillextras.ArmorLink.linkOfWearer(wearer.getUUID()) != null, "both ends know of it");
        check(armor.isSpectator() && armor.getCamera() == wearer, "the armour rides inside, seeing through its wearer");
        check(wearer.getAttributeValue(Attributes.ARMOR) == armour + 10, "wearer has half the armour's 20 armour: " + wearer.getAttributeValue(Attributes.ARMOR));
        check(wearer.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 4, "and half its 8 toughness");
        check(wearer.getMaxHealth() == health + 8, "and a fifth of its 40 health: " + wearer.getMaxHealth());
        check(Math.abs(wearer.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) - (resist + 0.2)) < 1e-9, "and two fifths of its footing");
        check(marked(wearer, zavi.skillextras.ArmorLink.look("guardian_armor")) && !marked(wearer, zavi.skillextras.ArmorLink.look("living_armor")),
                "the wearer is marked as wearing a Guardian, for every player's game to draw");
        check(Math.abs(speed(wearer) - speed * 0.9) < 1e-9, "but is a tenth slower: " + speed(wearer) + " of " + speed);
        check(!zavi.skillextras.ArmorLink.equip(person(ctx, "Second", 2, 5, 5), wearer, form("living_armor")), "nobody wears two armours");
        check(!zavi.skillextras.ArmorLink.equip(armor, still(ctx, EntityType.ZOMBIE, 6, 6), form("living_armor")), "and an armour is worn by one at a time");

        ctx.runAfterDelay(5, () -> {
            check(wearer.getAttributeValue(Attributes.ARMOR) == armour + 10, "five ticks on, the same armour (not added twice): " + wearer.getAttributeValue(Attributes.ARMOR));
            armor.getAttribute(Attributes.ARMOR).setBaseValue(40);   // the armour grows stronger
        });
        ctx.runAfterDelay(10, () -> {
            check(zavi.skillextras.ArmorLink.worn(armor.getUUID()), "still worn ten ticks on");
            check(wearer.getAttributeValue(Attributes.ARMOR) == armour + 20, "a stronger armour gives more: half of 40 now: " + wearer.getAttributeValue(Attributes.ARMOR));
            check(zavi.skillextras.ArmorLink.takeOff(wearer), "the wearer can take it off");
            check(wearer.getAttributeValue(Attributes.ARMOR) == armour && wearer.getMaxHealth() == health && speed(wearer) == speed
                    && wearer.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 0, "taken off, the wearer is as before");
            check(!marked(wearer, zavi.skillextras.ArmorLink.look("guardian_armor")), "and no longer marked");
            check(!armor.isSpectator() && armor.getCamera() == armor, "and the armour is itself again, in the mode it was in");
            check(armor.getTags().stream().noneMatch(t -> t.startsWith("tensura_skill_extras_worn_")), "with no note left on it");
            check(armor.distanceTo(wearer) < 0.01, "standing where its wearer stands");
            check(!zavi.skillextras.ArmorLink.takeOff(wearer), "there is nothing more to take off");
            ctx.succeed();
        });
    }

    /** The armour takes its share of each hit for its wearer, breaks before it dies of it, and must then rest. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void armorSharesBlowsAndBreaks(GameTestHelper ctx) {
        floor(ctx);
        ServerPlayer armor = person(ctx, "Dented", 3, 3, 3);
        Zombie wearer = still(ctx, EntityType.ZOMBIE, 4, 4);
        check(wear(armor, wearer, "fortress_armor"), "put on");
        float before = wearer.getHealth(), mine = armor.getHealth();
        wearer.invulnerableTime = 0;
        wearer.hurt(ctx.getLevel().damageSources().magic(), 8f);
        float lost = before - wearer.getHealth(), taken = mine - armor.getHealth();
        check(taken > 0, "the armour took some of the blow: " + taken);
check(Math.abs(lost - 4f) < 1e-3 && Math.abs(taken - 6f) < 1e-3, "of a blow of 8 a Fortress takes half, and takes it half as hard again: wearer " + lost + ", armour " + taken);

        ctx.runAfterDelay(12, () -> {
            armor.setHealth(6f);
            float had = wearer.getHealth();
            wearer.invulnerableTime = 0;
            wearer.hurt(ctx.getLevel().damageSources().magic(), 10f);
            check(!zavi.skillextras.ArmorLink.worn(armor.getUUID()), "beaten down to two hearts, the armour breaks and falls off");
            check(armor.isAlive() && armor.getHealth() >= 1f && armor.getHealth() <= 4f, "alive, with what little it had left: " + armor.getHealth());
            check(Math.abs(had - wearer.getHealth() - 5f) < 1e-3, "having still taken its half of that blow: wearer lost " + (had - wearer.getHealth()));
            check(zavi.skillextras.ArmorLink.resting(armor), "and it must rest");
            check(!wear(armor, wearer, "fortress_armor"), "so it cannot be worn again yet");
            check(wearer.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 0, "and the wearer has lost what it gave");
            ctx.succeed();
        });
    }

    /** A Fortress takes the blow that would have killed its wearer; a plain Living Armor does not. A Berserker's wearer is healed by the harm they do. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void armorSavesAndFeeds(GameTestHelper ctx) {
        floor(ctx);
        ServerPlayer fortress = person(ctx, "Wall", 4, 2, 2);
        Zombie saved = still(ctx, EntityType.ZOMBIE, 2, 3);
        check(wear(fortress, saved, "fortress_armor"), "fortress on");
        saved.hurt(ctx.getLevel().damageSources().magic(), 10000f);
        check(saved.isAlive() && saved.getHealth() > 0, "the wearer of a Fortress survives a killing blow: " + saved.getHealth());
        check(!zavi.skillextras.ArmorLink.worn(fortress.getUUID()) && zavi.skillextras.ArmorLink.resting(fortress), "which breaks the armour");
        check(fortress.isAlive(), "but does not kill it");

        ServerPlayer plain = person(ctx, "Tin", 5, 5, 2);
        Zombie doomed = still(ctx, EntityType.ZOMBIE, 5, 3);
        check(wear(plain, doomed, "living_armor"), "plain armour on");
        doomed.hurt(ctx.getLevel().damageSources().magic(), 10000f);
        check(!doomed.isAlive(), "a plain Living Armor does not save its wearer");

        ServerPlayer rage = person(ctx, "Rage", 6, 2, 6);
        Zombie biter = still(ctx, EntityType.ZOMBIE, 3, 6);
        Pig bitten = still(ctx, EntityType.PIG, 4, 6);
        double health = biter.getMaxHealth();
        check(wear(rage, biter, "berserker_armor"), "berserker on");
        check(Math.abs(biter.getMaxHealth() - health * 0.6) < 1e-6, "a Berserker takes two fifths of its wearer's health: " + biter.getMaxHealth());
        check(biter.getHealth() <= biter.getMaxHealth(), "and their health comes down with it");
        biter.setHealth(4f);
        bitten.hurt(ctx.getLevel().damageSources().mobAttack(biter), 6f);
        check(Math.abs(biter.getHealth() - 4.6f) < 1e-3, "and heals them by a tenth of the harm they do: " + biter.getHealth());
        ctx.runAfterDelay(3, () -> {
            check(!zavi.skillextras.ArmorLink.worn(plain.getUUID()), "an armour whose wearer died is no longer worn");
            check(!plain.isSpectator(), "and is itself again");
            zavi.skillextras.ArmorLink.takeOff(biter);
            ctx.succeed();
        });
    }

    /** A player is only ever worn on by saying yes: asking, refusing, accepting, and an asking that runs out. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
    public void armorMustBeAccepted(GameTestHelper ctx) {
        floor(ctx);
        ServerPlayer armor = person(ctx, "Asker", 7, 3, 3);
        body(armor, 12, 0, 30, 1, 0.3);
        ServerPlayer asked = person(ctx, "Asked", 8, 4, 4);
        ServerPlayer far = person(ctx, "Faraway", 9, 4, 4);
        far.setPos(far.getX() + 40, far.getY(), far.getZ());
        check(!zavi.skillextras.ArmorLink.answer(asked, true), "nobody has asked yet");
        check("tensura_skill_extras.armor.too_far".equals(zavi.skillextras.ArmorLink.request(armor, far, form("living_armor"))), "too far away to ask");
        check("tensura_skill_extras.armor.cannot".equals(zavi.skillextras.ArmorLink.request(armor, armor, form("living_armor"))), "it cannot wear itself");

        check(zavi.skillextras.ArmorLink.request(armor, asked, form("living_armor")) == null, "the asking goes out");
        check(!zavi.skillextras.ArmorLink.worn(armor.getUUID()), "asking alone puts nothing on");
        check(zavi.skillextras.ArmorLink.answer(asked, false) && !zavi.skillextras.ArmorLink.worn(armor.getUUID()), "no means no");
        check(!zavi.skillextras.ArmorLink.answer(asked, true), "and a yes afterwards answers nothing");

        check(zavi.skillextras.ArmorLink.request(armor, asked, form("living_armor")) == null, "asked again");
        check(zavi.skillextras.ArmorLink.answer(asked, true), "yes");
        check(zavi.skillextras.ArmorLink.worn(armor.getUUID()) && zavi.skillextras.ArmorLink.linkOfWearer(asked.getUUID()) != null, "and it is worn");
        check(asked.getAttributeValue(Attributes.ARMOR) == 6, "the player wearing it has its armour: " + asked.getAttributeValue(Attributes.ARMOR));
        check(zavi.skillextras.ArmorLink.unequip(armor.getUUID(), zavi.skillextras.ArmorLink.End.LEFT), "the armour can step out by itself");
        check(asked.getAttributeValue(Attributes.ARMOR) == 0 && !armor.isSpectator(), "and both are as before");

        Config.get().armorRequestSeconds = 5;
        check(zavi.skillextras.ArmorLink.request(armor, asked, form("living_armor")) == null, "asked a third time");
        Config.get().armorRequestSeconds = 30;
        ctx.runAfterDelay(125, () -> {
            check(!zavi.skillextras.ArmorLink.answer(asked, true), "an asking that has run out cannot be accepted");
            check(!zavi.skillextras.ArmorLink.worn(armor.getUUID()), "so nothing is worn");
            ctx.succeed();
        });
    }

    /** The six arts, one after another on one wearing, and the two combos that come of doing them in the right order. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void armorArtsAndCombos(GameTestHelper ctx) {
        floor(ctx);
        ServerPlayer armor = person(ctx, "Artist", 10, 3, 3);
        body(armor, 20, 0, 40, 4, 0);
        Zombie wearer = still(ctx, EntityType.ZOMBIE, 4, 4);
        Zombie foe = still(ctx, EntityType.ZOMBIE, 5, 4);
        check(wear(armor, wearer, "living_armor"), "worn");
        var link = zavi.skillextras.ArmorLink.linkOfArmor(armor.getUUID());
        var arts = link.arts;
        int now = ctx.getLevel().getServer().getTickCount();

        // Blood Transfusion: the armour's health for the wearer's.
        wearer.setHealth(wearer.getMaxHealth());   // wearing the armour raised it
        check(!zavi.skillextras.ArmorArts.transfuse(link, 0.05, 1.0), "a wearer in full health needs no blood");
        wearer.setHealth(10f);
        check(zavi.skillextras.ArmorArts.transfuse(link, 0.05, 1.0), "a hurt one is given it");
        check(armor.getHealth() == 38f && wearer.getHealth() == 12f, "5% of the armour's 40 health goes to the wearer: armour " + armor.getHealth() + ", wearer " + wearer.getHealth());
        zavi.skillextras.ArmorLink.refresh(link);
        check(marked(wearer, zavi.skillextras.ArmorLink.lit("red")), "and the armour is lit red");
        armor.setHealth(5f);
        check(!zavi.skillextras.ArmorArts.transfuse(link, 0.05, 1.0) && armor.getHealth() == 5f, "an armour near breaking gives no more");
        armor.setHealth(40f);

        // Empower: it is the wearer's own next blow that carries it.
        float before = foe.getHealth();
        zavi.skillextras.ArmorArts.empower(link, 9, 120);
        check(arts.empowered(now) && foe.getHealth() == before, "empowered, and nothing happens until the wearer strikes");
        foe.invulnerableTime = 0;
        foe.hurt(ctx.getLevel().damageSources().mobAttack(wearer), 1f);
        check(before - foe.getHealth() > 7f, "the wearer's blow lands with the armour's strength behind it: " + (before - foe.getHealth()));
        check(!arts.empowered(now), "and that spends it");
        float after = foe.getHealth();
        foe.invulnerableTime = 0;
        foe.hurt(ctx.getLevel().damageSources().mobAttack(wearer), 1f);
        check(after - foe.getHealth() < 2f, "the next blow is an ordinary one: " + (after - foe.getHealth()));

        // Retribution, then Bulwark: an Iron Maiden.
        zavi.skillextras.ArmorArts.retribution(link, 0.3, 120);
        float foeHad = foe.getHealth();
        wearer.setHealth(wearer.getMaxHealth());
        wearer.invulnerableTime = 0;
        wearer.hurt(ctx.getLevel().damageSources().mobAttack(foe), 10f);
        float thrown = foeHad - foe.getHealth();
        check(thrown > 0.5f, "whoever strikes the wearer takes part of it back: " + thrown);
        check(arts.combos.isEmpty(), "no combo yet");
        zavi.skillextras.ArmorArts.bulwark(link, 100);
        check(arts.combos.equals(java.util.List.of("iron_maiden")) && arts.ironMaiden(now), "Retribution then Bulwark is an Iron Maiden: " + arts.combos);
        float wearerHad = wearer.getHealth(), plate = armor.getHealth();
        foeHad = foe.getHealth();
        wearer.invulnerableTime = 0;
        wearer.hurt(ctx.getLevel().damageSources().mobAttack(foe), 10f);
        check(Math.abs(wearer.getHealth() - wearerHad) < 1e-3, "behind a Bulwark the wearer loses nothing: " + (wearerHad - wearer.getHealth()));
        check(plate - armor.getHealth() > 3f, "the armour takes all of it, and harder: " + (plate - armor.getHealth()));
        check(foeHad - foe.getHealth() > thrown * 1.5f, "and an Iron Maiden throws back twice as much: " + (foeHad - foe.getHealth()) + " after " + thrown);

        // Bulwark, then Aura Burst: a Fortress Nova.
        Pig bystander = still(ctx, EntityType.PIG, 7, 7);    // further than the burst's own reach, inside a nova's
        float pigHad = bystander.getHealth();
        Vec3 foeStood = foe.position();
        var hit = zavi.skillextras.ArmorArts.auraBurst(link, 3.0, 2.0, 0.6, 60);
        check(arts.combos.equals(java.util.List.of("iron_maiden", "fortress_nova")), "Bulwark then Aura Burst is a Fortress Nova: " + arts.combos);
        check(hit.contains(foe) && hit.contains(bystander) && !hit.contains(wearer), "it reaches twice as far, and spares the wearer: " + hit.size());
        check(pigHad - bystander.getHealth() > 1f, "and hurts what it reaches");
        ctx.runAfterDelay(3, () -> {
            check(Pressure.slowOf(foe) == 1.0 && Pressure.slowOf(bystander) == 1.0, "what a Fortress Nova hits is held still: " + Pressure.slowOf(foe));
            check(wearer.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(Pressure.MODIFIER) == null, "the wearer is not");
            check(marked(wearer, zavi.skillextras.ArmorLink.lit("violet")), "and the armour is lit violet");
            // the burst throws the foe back, now and then right out of the slowing's reach: stand it where it was for what follows
            foe.setDeltaMovement(Vec3.ZERO);
            foe.setPos(foeStood.x, foeStood.y, foeStood.z);
        });
        ctx.runAfterDelay(50, () -> {
            check(Pressure.slowOf(foe) > 0 && Pressure.slowOf(foe) < 1.0, "then only slowed: " + Pressure.slowOf(foe));
            check(!marked(wearer, zavi.skillextras.ArmorLink.lit("violet")), "and the light has gone out");
        });
        ctx.runAfterDelay(75, () -> {
            check(Pressure.slowOf(foe) == 0, "and then let go");
            zavi.skillextras.ArmorLink.takeOff(wearer);
            check(!marked(wearer, zavi.skillextras.ArmorLink.lit("blue")) && !marked(wearer, zavi.skillextras.ArmorLink.look("living_armor")), "taken off, no marks are left");
            ctx.succeed();
        });
    }

    /** Empower, landed by the wearer, then Blood Transfusion is a Vampiric Edge; Purge cleans the wearer; an art used too late is no combo. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
    public void armorVampiricEdgeAndPurge(GameTestHelper ctx) {
        floor(ctx);
        ServerPlayer armor = person(ctx, "Leech", 11, 3, 3);
        body(armor, 20, 0, 40, 4, 0);
        Zombie wearer = still(ctx, EntityType.ZOMBIE, 4, 4);
        Zombie foe = still(ctx, EntityType.ZOMBIE, 5, 4);
        check(wear(armor, wearer, "living_armor"), "worn");
        var link = zavi.skillextras.ArmorLink.linkOfArmor(armor.getUUID());
        int now = ctx.getLevel().getServer().getTickCount();

        wearer.setHealth(10f);
        zavi.skillextras.ArmorArts.empower(link, 5, 120);
        check(zavi.skillextras.ArmorArts.transfuse(link, 0.05, 1.0) && link.arts.combos.isEmpty() && armor.getHealth() == 38f,
                "an Empower that has not landed makes no combo: the blood is paid for");
        foe.invulnerableTime = 0;
        foe.hurt(ctx.getLevel().damageSources().mobAttack(wearer), 1f);
        check(zavi.skillextras.ArmorArts.transfuse(link, 0.05, 1.0), "landed, then blood");
        check(link.arts.combos.equals(java.util.List.of("vampiric_edge")) && link.arts.vampiric(now), "is a Vampiric Edge: " + link.arts.combos);
        check(armor.getHealth() == 38f && wearer.getHealth() == 14f, "which heals the wearer at no cost to the armour: armour " + armor.getHealth() + ", wearer " + wearer.getHealth());

        wearer.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 600));
        wearer.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 600));
        wearer.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE, 600));
        check(zavi.skillextras.ArmorArts.purge(link, 0.3, 80) == 2, "Purge takes off the two harmful effects");
        check(wearer.hasEffect(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE) && !wearer.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS), "and leaves the good one");
        double slowed = speed(wearer);
        zavi.skillextras.ArmorLink.refresh(link);
        check(speed(wearer) > slowed * 1.25, "and the wearer is faster for a moment: " + speed(wearer) + " from " + slowed);

        // Bulwark, a long wait, then Aura Burst: too late for a Fortress Nova.
        zavi.skillextras.ArmorArts.bulwark(link, 400);
        ctx.runAfterDelay(120, () -> {
            zavi.skillextras.ArmorArts.auraBurst(link, 3.0, 0, 0.6, 20);
            check(link.arts.combos.equals(java.util.List.of("vampiric_edge")), "an art used more than five seconds after the other is no combo: " + link.arts.combos);
            check(Math.abs(speed(wearer) - slowed) < slowed * 0.05, "and Purge's speed has worn off: " + speed(wearer));
            zavi.skillextras.ArmorLink.takeOff(wearer);
            ctx.succeed();
        });
    }

    /** Every sound the mod names has its recording, and every form its four pictures. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void armorFilesAreThere(GameTestHelper ctx) {
        for (String name : zavi.skillextras.Sounds.NAMES) {
            check(Config.class.getResource("/assets/tensura_skill_extras/sounds/armor/" + name + ".ogg") != null, "the sound " + name + " has a recording");
        }
        for (String form : zavi.skillextras.ArmorLink.FORMS) {
            for (String sheet : java.util.List.of("_1", "_2", "_glow_1", "_glow_2")) {
                check(Config.class.getResource("/assets/tensura_skill_extras/textures/models/living_armor/" + form + sheet + ".png") != null, form + sheet + " is painted");
            }
            check(Config.class.getResource("/assets/tensura_skill_extras/textures/models/living_armor/sheen_" + form + ".png") != null, form + " has its sheen");
        }
        for (String colour : zavi.skillextras.ArmorLink.COLOURS) {
            for (int n = 0; n < 4; n++) {
                check(Config.class.getResource("/assets/tensura_skill_extras/textures/models/living_armor/aura_" + colour + "_" + n + ".png") != null, "the " + colour + " aura " + n + " is painted");
            }
        }
        check(Config.class.getResource("/assets/tensura_skill_extras/textures/models/living_armor/light.png") == null, "no plain white sheet is left");
        check(zavi.skillextras.ArmorLink.FORMS.equals(new java.util.ArrayList<>(new Config().armorForms().keySet())), "the forms are the settings' forms");
        ctx.succeed();
    }

    /** Random numbers that are whatever the test says: 0.5 makes every blow its plain size, 0 makes a Possess work and 0.99 fail. */
    private static final class Dice extends net.minecraft.world.level.levelgen.LegacyRandomSource {
        double next = 0.5;

        Dice() {
            super(0L);
        }

        @Override
        public double nextDouble() {
            return next;
        }
    }

    private static final class Ends implements zavi.skillextras.PossessionDuel.Outcome {
        int won, lost, fled;

        @Override
        public void won(ServerPlayer player, LivingEntity mob) {
            won++;
        }

        @Override
        public void lost(ServerPlayer player, LivingEntity mob, boolean gaveUp) {
            lost++;
            if (gaveUp) {
                fled++;
            }
        }
    }

    private static boolean about(double a, double b) {
        return Math.abs(a - b) < 0.01;
    }

    /** A possession battle, move by move, with the dice fixed. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void possessionBattle(GameTestHelper ctx) {
        floor(ctx);
        var D = zavi.skillextras.PossessionDuel.class;
        ServerPlayer player = person(ctx, "Duellist", 61, 2, 2);
        Zombie mob = ctx.spawn(EntityType.ZOMBIE, new BlockPos(4, 2, 2));
        Dice dice = new Dice();
        Ends ends = new Ends();
        var duel = zavi.skillextras.PossessionDuel.start(player, mob, 1.0, dice, ends);
        check(duel != null && zavi.skillextras.PossessionDuel.in(player) && zavi.skillextras.PossessionDuel.in(mob), "a battle begins");
        check(zavi.skillextras.PossessionDuel.start(player, mob, 1.0, dice, ends) == null, "and not a second one on top of it");
        check(mob.isNoAi(), "the mob stands still for it");
        check(about(duel.will, 100) && about(duel.foeWill, 100) && about(duel.chance(), 0.15), "an unhurt equal starts at full will, 15% to possess: " + duel.chance());
        float had = mob.getHealth();
        mob.hurt(ctx.getLevel().damageSources().generic(), 5f);
        check(mob.getHealth() == had, "nothing from outside hurts the mob meanwhile");

        check(zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.STRIKE), "a move is taken");
        check(about(duel.foeWill, 78) && about(duel.will, 84), "Soul Strike takes 22, the mob answers with 16: " + duel.foeWill + " " + duel.will);
        zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.GUARD);
        check(about(duel.foeWill, 78) && about(duel.will, 76), "Guard halves its blow: " + duel.will);
        zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.DRAIN);
        check(about(duel.foeWill, 66) && about(duel.will, 66), "Drain takes 12 and gives 6 back, and the guard is over: " + duel.foeWill + " " + duel.will);
        check(duel.chance() > 0.4, "the chance has grown as its will fell: " + duel.chance());
        dice.next = 0.99;
        zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.POSSESS);
        check(duel.end == zavi.skillextras.PossessionDuel.End.NONE && ends.won == 0 && duel.will < 66, "a failed Possess costs the turn");
        dice.next = 0.0;
        zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.POSSESS);
        check(duel.end == zavi.skillextras.PossessionDuel.End.WON && ends.won == 1 && ends.lost == 0, "a Possess that works wins it, once");
        check(!mob.isNoAi() && !zavi.skillextras.PossessionDuel.in(mob) && !zavi.skillextras.PossessionDuel.in(player), "and the mob is let go");
        check(!zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.STRIKE), "no move after the end");
        mob.invulnerableTime = 0;
        mob.hurt(ctx.getLevel().damageSources().generic(), 5f);
        check(mob.getHealth() < had, "and can be hurt again");

        // a mob with twice the player's EP, already beaten to half its health
        mob.setHealth(mob.getMaxHealth() / 2);
        dice.next = 0.5;
        var hard = zavi.skillextras.PossessionDuel.start(player, mob, 2.0, dice, ends);
        check(about(hard.foeWill, 50), "a mob at half health starts with half its will: " + hard.foeWill);
        check(about(hard.chance(), (1 - 0.85 * 0.5) / 2), "twice the EP halves the chance: " + hard.chance());
        mob.setHealth(mob.getMaxHealth());
        var fresh = new zavi.skillextras.PossessionDuel.Duel[1];
        zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.STRIKE);
        check(about(hard.foeWill, 50 - 22 / Math.sqrt(2)) && about(hard.will, 100 - 16 * Math.sqrt(2)), "and it is hit less and hits harder: " + hard.foeWill + " " + hard.will);
        for (int i = 0; i < 4 && hard.end == zavi.skillextras.PossessionDuel.End.NONE; i++) {
            zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.GUARD);
        }
        check(hard.end == zavi.skillextras.PossessionDuel.End.NONE, "guarding holds out a while");
        dice.next = 0.99;
        while (hard.end == zavi.skillextras.PossessionDuel.End.NONE && hard.turns < 40) {
            zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.POSSESS);
        }
        check(hard.end == zavi.skillextras.PossessionDuel.End.LOST && ends.lost == 1 && ends.fled == 0, "the player's will running out loses it: " + hard.end);
        check(!mob.isNoAi(), "the mob is let go after a loss too");

        // no will left: Possess always works, whatever the dice
        dice.next = 0.5;
        var worn = zavi.skillextras.PossessionDuel.start(player, mob, 0.6, dice, ends);
        while (worn.foeWill > 0 && worn.turns < 40) {
            zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.STRIKE);
        }
        dice.next = 0.999;
        check(worn.end == zavi.skillextras.PossessionDuel.End.NONE && worn.chance() == 1.0, "a mob with no will left cannot resist");
        zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.POSSESS);
        check(worn.end == zavi.skillextras.PossessionDuel.End.WON && ends.won == 2, "and is possessed");

        // giving up, running out of time, and the mob dying under it
        var left = zavi.skillextras.PossessionDuel.start(player, mob, 1.0, dice, ends);
        zavi.skillextras.PossessionDuel.act(player, zavi.skillextras.PossessionDuel.Move.FLEE);
        check(left.end == zavi.skillextras.PossessionDuel.End.FLED && ends.lost == 2 && ends.fled == 1, "giving up counts as a loss");
        dice.next = 0.5;
        var slow = zavi.skillextras.PossessionDuel.start(player, mob, 1.0, dice, ends);
        slow.deadline = 0;
        zavi.skillextras.PossessionDuel.tick(ctx.getLevel().getServer());
        check(slow.turns == 1 && about(slow.will, 92), "out of time, Guard is chosen: " + slow.will);
        mob.discard();
        zavi.skillextras.PossessionDuel.tick(ctx.getLevel().getServer());
        check(slow.end == zavi.skillextras.PossessionDuel.End.BROKEN && ends.lost == 2 && ends.won == 2 && !zavi.skillextras.PossessionDuel.in(player),
                "a battle whose mob is gone just stops, at no cost");
        ctx.succeed();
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
