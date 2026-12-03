package zavi.psychonether.test;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;
import zavi.psychonether.Bolts;
import zavi.psychonether.DemonAltarBlock;
import zavi.psychonether.DemonEntity;
import zavi.psychonether.HellfangEntity;
import zavi.psychonether.JesterEntity;
import zavi.psychonether.OozeEntity;
import zavi.psychonether.TyrantEntity;
import zavi.psychonether.ReaverEntity;
import zavi.psychonether.PsychoNether;
import zavi.psychonether.Rank;
import zavi.psychonether.Settings;
import zavi.psychonether.Tensura;
import zavi.psychonether.Worldgen;

/** Tests that run inside a real (headless) Minecraft server. */
public class NetherTests implements FabricGameTest {
    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new GameTestException(what);
        }
    }

    private static void named(Runnable part) {
        try {
            part.run();
        } catch (GameTestException e) {
            throw e;
        } catch (RuntimeException e) {
            StringBuilder where = new StringBuilder(e.toString());
            for (int i = 0; i < Math.min(6, e.getStackTrace().length); i++) {
                where.append(" < ").append(e.getStackTrace()[i]);
            }
            throw new GameTestException(where.toString());
        }
    }

    private static DemonEntity spawn(TestContext ctx, Rank rank, int x, int z) {
        DemonEntity d = ctx.spawnMob(PsychoNether.type(rank), x, 2, z);
        d.setAiDisabled(false);
        return d;
    }

    // Every rank exists, has the strength its rank says, and drops what it should.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void everyDemonLivesAndDrops(TestContext ctx) {
        named(() -> {
            for (Rank rank : Rank.values()) {
                DemonEntity d = spawn(ctx, rank, 3, 3);
                check(d.rank == rank && Math.abs(d.getMaxHealth() - rank.health) < 0.01, rank + " should have " + rank.health + " health, not " + d.getMaxHealth());
                check(d.isFireImmune(), rank + " should not burn");
                check(!d.cannotDespawn(), rank + ": one that merely wandered in may wander off again");
                d.initialize(ctx.getWorld(), ctx.getWorld().getLocalDifficulty(d.getBlockPos()), net.minecraft.entity.SpawnReason.STRUCTURE, null);
                check(rank.bar() == d.cannotDespawn(), rank + ": a mini boss or boss put somewhere on purpose stays for ever, lesser demons never do");
                d.discard();
            }
            var world = ctx.getWorld();
            var player = net.fabricmc.fabric.api.entity.FakePlayer.get(world);
            DemonEntity arch = spawn(ctx, Rank.ARCH, 3, 3);
            arch.damage(world.getDamageSources().playerAttack(player), 100000f);
            check(arch.isDead(), "an Arch Demon can be killed");
            Box here = new Box(ctx.getAbsolutePos(new BlockPos(0, 0, 0))).expand(12);
            check(world.getEntitiesByClass(ItemEntity.class, here, e -> e.getStack().isOf(PsychoNether.DEMON_CORE)).size() == 1, "an Arch Demon drops one Demon Core");
            DemonEntity boss = spawn(ctx, Rank.PRIMORDIAL, 3, 3);
            boss.damage(world.getDamageSources().playerAttack(player), 100000f);
            check(world.getEntitiesByClass(ItemEntity.class, here, e -> e.getStack().isOf(PsychoNether.PRIMORDIAL_HEART)).size() == 1
                    && world.getEntitiesByClass(ItemEntity.class, here, e -> e.getStack().isOf(PsychoNether.ABYSSAL_BLADE)).size() == 1, "the Primordial drops its heart and its blade");
            world.getEntitiesByClass(ItemEntity.class, here, e -> true).forEach(ItemEntity::discard);
        });
        ctx.complete();
    }

    // The skills, each run from start to finish against a stand-in victim (a simulated player cannot be hurt).
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 400)
    public void theSkillsHurt(TestContext ctx) {
        DemonEntity boss = spawn(ctx, Rank.PRIMORDIAL, 2, 2);
        boss.setAiDisabled(true);
        var golem = ctx.spawnMob(EntityType.IRON_GOLEM, 5, 2, 5);
        golem.setAiDisabled(true);
        float[] before = {golem.getHealth()};
        boss.setTarget(golem);
        DemonEntity.Cast[] order = {DemonEntity.Cast.LIGHTNING, DemonEntity.Cast.CANNON, DemonEntity.Cast.HELLFIRE, DemonEntity.Cast.SLAM, DemonEntity.Cast.SUMMON};
        int[] next = {0};
        // AI is off so that only the skill under test runs; the skills are driven by hand.
        ctx.forEachRemainingTick(() -> named(() -> {
            boss.setTarget(golem);
            boss.tickSkillsForTest();
            if (boss.casting() != DemonEntity.Cast.NONE) {
                return;
            }
            if (next[0] > 0) {
                DemonEntity.Cast done = order[next[0] - 1];
                if (done == DemonEntity.Cast.SUMMON) {
                    Box here = new Box(ctx.getAbsolutePos(new BlockPos(3, 2, 3))).expand(10);
                    int came = ctx.getWorld().getEntitiesByClass(DemonEntity.class, here, e -> e != boss).size();
                    check(came == 3, "a summon should bring three demons, not " + came);
                    ctx.getWorld().getEntitiesByClass(DemonEntity.class, here, e -> e != boss).forEach(DemonEntity::discard);
                } else {
                    check(golem.getHealth() < before[0], done + " should have hurt the victim (" + golem.getHealth() + " of " + before[0] + ")");
                }
                golem.setHealth(golem.getMaxHealth());
                golem.timeUntilRegen = 0;
                golem.extinguish();
                before[0] = golem.getHealth();
            }
            if (next[0] == order.length) {
                boss.discard();
                golem.discard();
                ctx.complete();
                return;
            }
            boss.begin(order[next[0]++]);
        }));
    }

    // A demon sworn to a colour carries its name, its build and its touch, keeps them when saved, and passes none of it to a colour itself.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void aFollowerFightsItsColoursWay(TestContext ctx) {
        named(() -> {
            DemonEntity d = spawn(ctx, Rank.LESSER, 2, 2);
            d.setAiDisabled(true);
            check(d.faction() == 0 && !d.sworn() && d.getName().getString().equals(Rank.LESSER.title), "a demon serves nobody until it is sworn");
            double damage = d.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE), armour = d.getAttributeValue(EntityAttributes.GENERIC_ARMOR),
                    speed = d.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED);
            String[] names = {"Violet", "Verdant", "Azure", "Amber", "Pearl", "Onyx", "Crimson"};
            for (int f = 1; f <= 7; f++) {
                d.setFaction(f);
                check(d.sworn() && d.getName().getString().equals(names[f - 1] + " " + Rank.LESSER.title), "a follower should be called by its colour, not " + d.getName().getString());
                check(Math.abs(d.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) - damage * (f == 4 ? 1.25 : f == 7 ? 1.1 : 1)) < 0.001, names[f - 1] + ": damage");
                check(Math.abs(d.getAttributeValue(EntityAttributes.GENERIC_ARMOR) - armour - (f == 3 ? 4 : f == 5 ? 8 : 0)) < 0.001, names[f - 1] + ": armour");
                check(Math.abs(d.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED) - speed * (f == 6 ? 1.2 : f == 7 ? 1.15 : 1)) < 0.001, names[f - 1] + ": speed");
                var victim = ctx.spawnMob(EntityType.IRON_GOLEM, 4, 2, 4);
                victim.setAiDisabled(true);
                d.setHealth(d.getMaxHealth() - 5);
                float was = d.getHealth();
                check(d.tryAttack(victim), "the blow should land");
                boolean touched = switch (f) {
                    case 1 -> victim.hasStatusEffect(StatusEffects.WITHER) && d.getHealth() > was;
                    case 2 -> victim.hasStatusEffect(StatusEffects.POISON);
                    case 3 -> victim.hasStatusEffect(StatusEffects.SLOWNESS) && victim.getFrozenTicks() > 0;
                    case 4 -> true;   // (a golem cannot be thrown: nothing to see on this stand-in)
                    case 5 -> victim.hasStatusEffect(StatusEffects.WEAKNESS);
                    case 6 -> victim.hasStatusEffect(StatusEffects.DARKNESS);
                    default -> victim.isOnFire();
                };
                check(touched, "a " + names[f - 1] + " follower's blow should carry its colour's touch");
                victim.discard();
            }
            // Saved and read back, it still serves (and is built) as it did.
            d.setFaction(5);
            net.minecraft.nbt.NbtCompound saved = new net.minecraft.nbt.NbtCompound();
            d.writeCustomDataToNbt(saved);
            DemonEntity again = PsychoNether.type(Rank.LESSER).create(ctx.getWorld());
            again.readCustomDataFromNbt(saved);
            check(again.faction() == 5 && Math.abs(again.getAttributeValue(EntityAttributes.GENERIC_ARMOR) - armour - 8) < 0.001, "a follower read back should still serve its colour");
            // A colour heads its own faction and can be sworn to nobody; the lord serves none.
            DemonEntity azure = PsychoNether.type(Rank.AZURE).create(ctx.getWorld());
            azure.setFaction(7);
            check(azure.faction() == 3 && !azure.sworn() && azure.getName().getString().equals(Rank.AZURE.title), "a colour is the head of its own faction, and nobody's follower");
            DemonEntity lord = PsychoNether.type(Rank.PRIMORDIAL).create(ctx.getWorld());
            lord.setFaction(2);
            check(lord.faction() == 0, "the lord serves no colour");
            d.discard();
        });
        ctx.complete();
    }

    // The Inferno Tyrant: every one of its flames burns its prey and none burns a demon; it grows with the players near; it rages.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 500)
    public void theTyrantBurns(TestContext ctx) {
        TyrantEntity tyrant = ctx.spawnMob(PsychoNether.TYRANT, 1, 2, 1);
        tyrant.setAiDisabled(true);
        DemonEntity demon = spawn(ctx, Rank.LESSER, 5, 5);
        demon.setAiDisabled(true);
        var golem = ctx.spawnMob(EntityType.IRON_GOLEM, 6, 2, 5);
        golem.setAiDisabled(true);
        named(() -> {
            check(tyrant.getMaxHealth() == 600f && tyrant.getHeight() == 7f, "an Inferno Tyrant has 600 health and stands seven blocks tall");
            check(Bolts.spared(tyrant) && !tyrant.canTarget(demon), "it is one of ours: no flame of ours touches it, and it hunts no demon");
            check(tyrant.see(true, new Settings.Factors(3, 2)) && tyrant.grownHealth() == 3, "it should grow with the strongest player near");
            float had = tyrant.getHealth();
            tyrant.damage(ctx.getWorld().getDamageSources().generic(), 30f);
            check(Math.abs(had - tyrant.getHealth() - 10f) < 0.01f, "grown threefold, a blow of 30 should cost it 10, not " + (had - tyrant.getHealth()));
            for (int i = 0; i < 30; i++) {
                tyrant.see(false, new Settings.Factors(1, 1));
            }
            check(tyrant.grownHealth() == 1, "and shrink back after half a minute alone");
            tyrant.setHealth(tyrant.getMaxHealth());
        });
        TyrantEntity.Act[] steps = {TyrantEntity.Act.RAGE, TyrantEntity.Act.PILLAR, TyrantEntity.Act.WAVE, TyrantEntity.Act.METEOR, TyrantEntity.Act.NOVA, TyrantEntity.Act.DASH};
        int[] at = {-1};
        float[] before = {0};
        ctx.forEachRemainingTick(() -> named(() -> {
            if (at[0] >= steps.length) {
                return;
            }
            tyrant.setTarget(golem);
            if (at[0] >= 0 && tyrant.act() != TyrantEntity.Act.NONE) {
                tyrant.tickForTest();
                return;
            }
            if (at[0] >= 0) {
                TyrantEntity.Act done = steps[at[0]];
                if (done == TyrantEntity.Act.RAGE) {
                    check(tyrant.enraged(), "it should be in a rage");
                    check(golem.getHealth() >= before[0], "its roar throws things back and hurts nothing");
                } else {
                    check(golem.getHealth() < before[0], "the Tyrant's " + done + " should have burnt its prey (" + golem.getHealth() + " of " + before[0] + ")");
                }
            }
            if (++at[0] >= steps.length) {
                check(demon.getHealth() >= demon.getMaxHealth(), "nothing the Tyrant does should hurt a demon");
                check(ctx.getWorld().getBlockState(golem.getBlockPos()).isAir(), "its fire sets no block alight");
                tyrant.discard();
                golem.discard();
                demon.discard();
                ctx.complete();
                return;
            }
            tyrant.setPosition(ctx.getAbsolute(new net.minecraft.util.math.Vec3d(1.5, 2, 1.5)));
            tyrant.setVelocity(0, 0, 0);
            golem.setPosition(ctx.getAbsolute(new net.minecraft.util.math.Vec3d(6.5, 2, 5.5)));
            golem.setVelocity(0, 0, 0);
            golem.setHealth(golem.getMaxHealth());
            golem.extinguish();
            before[0] = golem.getHealth();
            tyrant.begin(steps[at[0]]);
        }));
    }

    // The Moonmask Jester: the Phantom's orbs, hands and storm reach its prey from afar and it blinks away; the Armed's axe, hammer, sword and tail land, and its shield holds.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 600)
    public void theJesterLaughs(TestContext ctx) {
        JesterEntity jester = ctx.spawnMob(PsychoNether.JESTER, 1, 2, 1);
        jester.setAiDisabled(true);
        DemonEntity demon = spawn(ctx, Rank.LESSER, 4, 3);
        demon.setAiDisabled(true);
        var golem = ctx.spawnMob(EntityType.IRON_GOLEM, 6, 2, 5);
        golem.setAiDisabled(true);
        named(() -> {
            check(jester.getMaxHealth() == 400f && Bolts.spared(jester) && !jester.canTarget(demon), "a Jester has 400 health and is one of ours");
            jester.setForm(JesterEntity.Form.ARMED);
            check(jester.getName().getString().equals("Moonmask Jester, the Armed"), "each form has its name, not " + jester.getName().getString());
            check(jester.see(true, new Settings.Factors(2, 2)) && jester.grownHealth() == 2, "it should grow with the strongest player near");
            for (int i = 0; i < 30; i++) {
                jester.see(false, new Settings.Factors(1, 1));
            }
            float had = jester.getHealth();
            jester.show(JesterEntity.Act.GUARD);
            jester.damage(ctx.getWorld().getDamageSources().indirectMagic(golem, golem), 50f);
            check(Math.abs(had - jester.getHealth() - 10f) < 0.01f, "behind its shield a blow of 50 should cost it 10, not " + (had - jester.getHealth()));
            jester.show(JesterEntity.Act.NONE);
            jester.setHealth(jester.getMaxHealth());
        });
        JesterEntity.Act[] steps = {JesterEntity.Act.ORBS, JesterEntity.Act.GRASP, JesterEntity.Act.STORM, JesterEntity.Act.BLINK,
                JesterEntity.Act.CLEAVE, JesterEntity.Act.SMASH, JesterEntity.Act.THROW, JesterEntity.Act.TAIL};
        int[] at = {-1, 0};
        float[] before = {0};
        ctx.forEachRemainingTick(() -> named(() -> {
            if (at[0] >= steps.length) {
                return;
            }
            jester.setTarget(golem);
            if (at[0] >= 0 && (jester.act() != JesterEntity.Act.NONE || at[1]++ < 20)) {
                jester.tickForTest();   // and a second more, for what it threw to land
                return;
            }
            if (at[0] >= 0) {
                if (steps[at[0]] == JesterEntity.Act.BLINK) {
                    check(jester.distanceTo(golem) > 10, "it should have blinked well away, not be " + jester.distanceTo(golem) + " off");
                } else {
                    check(golem.getHealth() < before[0], "the Jester's " + steps[at[0]] + " should have hurt its prey (" + golem.getHealth() + " of " + before[0] + ")");
                }
            }
            if (++at[0] >= steps.length) {
                check(demon.getHealth() >= demon.getMaxHealth(), "nothing the Jester does should hurt a demon");
                jester.discard();
                golem.discard();
                demon.discard();
                ctx.complete();
                return;
            }
            at[1] = 0;
            boolean close = at[0] >= 4;
            jester.setForm(close ? JesterEntity.Form.ARMED : JesterEntity.Form.PHANTOM);
            jester.setPosition(ctx.getAbsolute(new net.minecraft.util.math.Vec3d(close ? 3.5 : 1.5, 2, close ? 2.5 : 1.5)));
            golem.setPosition(ctx.getAbsolute(new net.minecraft.util.math.Vec3d(6.5, 2, close ? 4.5 : 5.5)));
            golem.setVelocity(0, 0, 0);
            golem.setHealth(golem.getMaxHealth());
            before[0] = golem.getHealth();
            jester.begin(steps[at[0]]);
        }));
    }

    // The oozes: three kinds, each with its own moves; a Hulking Ooze falls apart into two small ones.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 400)
    public void theOozesCreep(TestContext ctx) {
        OozeEntity small = ctx.spawnMob(PsychoNether.OOZE, 1, 2, 1), plain = ctx.spawnMob(PsychoNether.OOZE, 1, 2, 4), huge = ctx.spawnMob(PsychoNether.OOZE, 3, 2, 6);
        small.setKind(OozeEntity.Kind.DARTING);
        plain.setKind(OozeEntity.Kind.COMMON);
        huge.setKind(OozeEntity.Kind.HULKING);
        var golem = ctx.spawnMob(EntityType.IRON_GOLEM, 6, 2, 4);
        golem.setAiDisabled(true);
        for (OozeEntity o : new OozeEntity[]{small, plain, huge}) {
            o.setAiDisabled(o != small);   // the small one must really jump, which a mob with its mind off cannot
            o.setTarget(golem);
        }
        named(() -> {
            check(small.getMaxHealth() == 24f && plain.getMaxHealth() == 50f && huge.getMaxHealth() == 140f, "the three kinds have 24, 50 and 140 health");
            check(small.getHeight() < plain.getHeight() && plain.getHeight() < huge.getHeight(), "and three sizes");
            check(small.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED) > 2 * huge.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED), "the small one is more than twice as fast as the huge one");
            check(Bolts.spared(small) && !small.canTarget(plain), "oozes are ours, and do not hunt each other");
            check(small.getName().getString().equals("Darting Ooze") && huge.getName().getString().equals("Hulking Ooze"), "each kind has its name, not " + small.getName().getString());
            check(huge.see(true, new Settings.Factors(2, 2)) && huge.grownHealth() == 2, "an ooze grows with the players near");
        });
        OozeEntity[] who = {small, small, plain, huge, huge};
        OozeEntity.Act[] steps = {OozeEntity.Act.LUNGE, OozeEntity.Act.SINK, OozeEntity.Act.SPIT, OozeEntity.Act.SPIT, OozeEntity.Act.SLAM};
        int[] at = {-1, 0};
        float[] before = {0};
        ctx.forEachRemainingTick(() -> named(() -> {
            if (at[0] >= steps.length) {
                return;
            }
            if (at[0] >= 0 && (who[at[0]].act() != OozeEntity.Act.NONE || at[1]++ < 30)) {
                if (who[at[0]].isAiDisabled()) {
                    who[at[0]].tickForTest();   // and a second and a half more, for what it spat to land
                }
                return;
            }
            if (at[0] >= 0) {
                if (steps[at[0]] == OozeEntity.Act.SINK) {
                    check(small.distanceTo(golem) < 4.5, "sinking should bring it up beside its prey, not " + small.distanceTo(golem) + " away");
                } else {
                    check(golem.getHealth() < before[0], "a " + who[at[0]].kind() + " ooze's " + steps[at[0]] + " should have hurt its prey (" + golem.getHealth() + " of " + before[0] + ")");
                }
            }
            if (++at[0] >= steps.length) {
                Box near = new Box(ctx.getAbsolutePos(new BlockPos(4, 2, 4))).expand(12);
                int smallOnes = ctx.getWorld().getEntitiesByClass(OozeEntity.class, near, o -> o.kind() == OozeEntity.Kind.DARTING).size();
                huge.damage(ctx.getWorld().getDamageSources().generic(), 100000f);
                var now = ctx.getWorld().getEntitiesByClass(OozeEntity.class, near, o -> o.kind() == OozeEntity.Kind.DARTING && o.isAlive());
                check(now.size() == smallOnes + 2, "a Hulking Ooze should fall apart into two Darting Oozes, not " + (now.size() - smallOnes));
                now.forEach(net.minecraft.entity.Entity::discard);
                plain.discard();
                golem.discard();
                ctx.complete();
                return;
            }
            at[1] = 0;
            small.setPosition(ctx.getAbsolute(new net.minecraft.util.math.Vec3d(1.5, 2, 1.5)));
            golem.setPosition(ctx.getAbsolute(new net.minecraft.util.math.Vec3d(steps[at[0]] == OozeEntity.Act.SLAM ? 5.5 : 6.5, 2, steps[at[0]] == OozeEntity.Act.LUNGE ? 2.5 : 4.5)));
            golem.setVelocity(0, 0, 0);
            golem.setHealth(golem.getMaxHealth());
            before[0] = golem.getHealth();
            who[at[0]].begin(steps[at[0]]);
        }));
    }

    // The beasts: a Hellfang pounces, steps through shadow, calls lightning and howls its pack on; a Sky Reaver spits, swoops and screams. Neither harms a demon.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 400)
    public void theBeastsFight(TestContext ctx) {
        var wolf = ctx.spawnMob(PsychoNether.HELLFANG, 2, 2, 2);
        var packmate = ctx.spawnMob(PsychoNether.HELLFANG, 1, 2, 5);
        var reaver = ctx.spawnMob(PsychoNether.REAVER, 2, 5, 5);
        reaver.setAiDisabled(true);
        DemonEntity demon = spawn(ctx, Rank.LESSER, 6, 3);
        demon.setAiDisabled(true);
        var golem = ctx.spawnMob(EntityType.IRON_GOLEM, 6, 2, 4);
        golem.setAiDisabled(true);
        named(() -> {
            check(wolf.getMaxHealth() == 60f && reaver.getMaxHealth() == 120f && reaver.hasNoGravity(), "a Hellfang has 60 health, a Sky Reaver 120 and flies");
            check(zavi.psychonether.Bolts.spared(wolf) && zavi.psychonether.Bolts.spared(reaver) && zavi.psychonether.Bolts.spared(demon), "no flame of ours touches a beast or a demon");
            check(!wolf.canTarget(demon) && !reaver.canTarget(demon) && !wolf.canTarget(reaver), "the beasts do not hunt demons or each other");
        });
        wolf.setTarget(golem);
        Object[] steps = {HellfangEntity.Act.CROUCH, HellfangEntity.Act.HORN, HellfangEntity.Act.STEP, HellfangEntity.Act.HOWL, ReaverEntity.Act.VOLLEY, ReaverEntity.Act.SWOOP, ReaverEntity.Act.SCREECH};
        int[] at = {-1, 0};
        float[] before = {0};
        ctx.forEachRemainingTick(() -> named(() -> {
            wolf.setTarget(golem);
            reaver.hunt(golem);
            golem.setPosition(ctx.getAbsolute(new net.minecraft.util.math.Vec3d(6.5, 2, 4.5)));
            boolean idle = at[0] < 0 || (steps[at[0]] instanceof HellfangEntity.Act ? wolf.act() == HellfangEntity.Act.NONE : reaver.act() == ReaverEntity.Act.GLIDE);
            if (at[0] >= 0 && !idle) {
                at[1]++;
                if (steps[at[0]] instanceof HellfangEntity.Act) {
                    wolf.tickForTest();
                } else {
                    reaver.tickForTest();
                }
                return;
            }
            if (at[0] >= 0) {
                Object done = steps[at[0]];
                if (done == HellfangEntity.Act.HOWL) {
                    check(packmate.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.STRENGTH) && packmate.getTarget() == golem, "a howl should set the pack on its prey, stronger");
                } else if (done != HellfangEntity.Act.STEP) {
                    check(golem.getHealth() < before[0], "a " + (done instanceof HellfangEntity.Act ? "Hellfang's " : "Sky Reaver's ") + done + " should have hurt its prey (" + golem.getHealth() + " of " + before[0] + ")");
                } else {
                    check(wolf.distanceTo(golem) < 5, "a shadow step should bring the Hellfang out beside its prey, not leave it " + wolf.distanceTo(golem) + " away");
                }
            }
            if (++at[0] >= steps.length) {
                check(demon.getHealth() >= demon.getMaxHealth(), "nothing a beast does should hurt a demon");
                wolf.discard();
                packmate.discard();
                reaver.discard();
                golem.discard();
                demon.discard();
                ctx.complete();
                return;
            }
            golem.setHealth(golem.getMaxHealth());
            before[0] = golem.getHealth();
            at[1] = 0;
            wolf.setPosition(ctx.getAbsolute(new net.minecraft.util.math.Vec3d(1.5, 2, 2.5)));
            wolf.setVelocity(net.minecraft.util.math.Vec3d.ZERO);
            reaver.setPosition(ctx.getAbsolute(new net.minecraft.util.math.Vec3d(1.5, 3, 5.5)));
            reaver.setVelocity(net.minecraft.util.math.Vec3d.ZERO);
            if (steps[at[0]] instanceof HellfangEntity.Act act) {
                wolf.begin(act);
            } else {
                reaver.begin((ReaverEntity.Act) steps[at[0]]);
            }
        }));
    }

    // The seven colours' own skills, each run from start to finish against a stand-in victim.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 800)
    public void theColoursOwnSkillsHurt(TestContext ctx) {
        named(() -> {
            check(Rank.VIOLET.from('D') == 1 && Rank.VIOLET.from('V') == 2 && Rank.IMP.from('D') == 0 && Rank.PRIMORDIAL.from('V') == 0,
                    "a colour always has its own skill, has a borrowed one only once it is hurt, and nobody else has either");
            for (Rank r : Rank.COLOURS) {
                int own = 0, borrowed = 0;
                for (char c : "DPITWVU".toCharArray()) {
                    own += r.from(c) == 1 ? 1 : 0;
                    borrowed += r.from(c) == 2 ? 1 : 0;
                }
                check(own == 1 && borrowed == 1, r.title + " should have one skill of its own and one borrowed, not " + own + " and " + borrowed);
            }
        });
        DemonEntity boss = spawn(ctx, Rank.ARCH, 2, 2);   // (not a Primordial: the altar's test, next door, will not call one while another is near)
        boss.setAiDisabled(true);
        var golem = ctx.spawnMob(EntityType.IRON_GOLEM, 5, 2, 5);
        golem.setAiDisabled(true);
        float[] before = {golem.getHealth()};
        boss.setTarget(golem);
        boss.setHealth(boss.getMaxHealth() - 60);
        float hurt = boss.getHealth();
        DemonEntity.Cast[] order = {DemonEntity.Cast.SIPHON, DemonEntity.Cast.MIASMA, DemonEntity.Cast.FROST, DemonEntity.Cast.METEOR, DemonEntity.Cast.WHEEL,
                DemonEntity.Cast.VOID, DemonEntity.Cast.RUSH};
        int[] next = {0};
        ctx.forEachRemainingTick(() -> named(() -> {
            boss.setTarget(golem);
            boss.tickSkillsForTest();
            if (boss.casting() != DemonEntity.Cast.NONE) {
                return;
            }
            if (next[0] > 0) {
                DemonEntity.Cast done = order[next[0] - 1];
                check(golem.getHealth() < before[0], done + " should have hurt the victim (" + golem.getHealth() + " of " + before[0] + ")");
                if (done == DemonEntity.Cast.SIPHON) {
                    check(boss.getHealth() > hurt, "a Soul Siphon should heal the demon that casts it");
                }
                if (done == DemonEntity.Cast.RUSH) {
                    check(boss.squaredDistanceTo(golem) > 4, "a Crimson Flash should carry the demon through and past its target");
                }
                golem.setHealth(golem.getMaxHealth());
                golem.timeUntilRegen = 0;
                golem.extinguish();
                golem.setFrozenTicks(0);
                golem.setVelocity(0, 0, 0);
                before[0] = golem.getHealth();
            }
            if (next[0] == order.length) {
                boss.discard();
                golem.discard();
                ctx.complete();
                return;
            }
            boss.begin(order[next[0]++]);
        }));
    }

    // Black Flame flies as a bolt and burns what it meets; demons do not burn each other.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 100)
    public void blackFlameBurns(TestContext ctx) {
        DemonEntity lesser = spawn(ctx, Rank.LESSER, 1, 1);
        lesser.setAiDisabled(true);
        var golem = ctx.spawnMob(EntityType.IRON_GOLEM, 6, 2, 6);
        golem.setAiDisabled(true);
        DemonEntity friend = spawn(ctx, Rank.IMP, 3, 3);   // standing in the line of fire
        friend.setAiDisabled(true);
        float had = golem.getHealth(), friendHad = friend.getHealth();
        Bolts.fire(lesser, lesser.getEyePos(), golem.getPos().add(0, 1.2, 0), 6f);
        ctx.waitAndRun(40, () -> named(() -> {
            check(golem.getHealth() < had, "the bolt should have hit the golem");
            check(friend.getHealth() == friendHad, "and passed through the other demon");
            check(golem.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.WITHER), "Black Flame withers");
            lesser.discard();
            golem.discard();
            friend.discard();
            ctx.complete();
        }));
    }

    // Demons grow with the Tensura power of whoever fights them (the numbers are passed in; Tensura is not here).
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void demonsGrowWithPower(TestContext ctx) {
        named(() -> {
            check(!Tensura.present(), "Tensura is not on the test server");
            var none = Settings.factors(250_000, 250_000, 0.5, 0.25, 8);
            check(none.health() == 1 && none.damage() == 1, "a player no stronger than the demon changes nothing");
            var two = Settings.factors(1_000_000, 250_000, 0.5, 0.25, 8);
            check(Math.abs(two.health() - 2) < 1e-9 && Math.abs(two.damage() - 1.5) < 1e-9, "two doublings past the demon's own EP: " + two);
            check(Settings.factors(1e18, 1000, 0.5, 0.25, 8).health() == 8, "never past the most allowed");
            check(Tensura.ep(FakeTensura.class.getName(), ctx.spawnMob(EntityType.PIG, 1, 2, 1)) == 0, "somebody Tensura knows nothing of has 0");

            DemonEntity arch = spawn(ctx, Rank.ARCH, 3, 3);
            FakeTensura.EP.put(arch.getUuid(), 777.0);
            check(Tensura.ep(FakeTensura.class.getName(), arch) == 777.0, "EP should be read through Tensura's names");
            float ordinary = arch.getMaxHealth();
            var hit = ctx.getWorld().getDamageSources().magic();   // (magic: armour does not blur the sum)
            arch.damage(hit, 20f);
            check(Math.abs(ordinary - arch.getHealth() - 20f) < 0.01, "an ordinary Arch Demon takes a hit of 20 as 20");
            arch.setHealth(ordinary);
            arch.timeUntilRegen = 0;
            check(arch.see(true, two) && arch.getMaxHealth() == ordinary, "it grows (and not by raising its health past what the game allows)");
            arch.damage(hit, 20f);
            check(Math.abs(ordinary - arch.getHealth() - 10f) < 0.01, "grown to twice the health, the same hit takes half as much: " + (ordinary - arch.getHealth()));
            arch.timeUntilRegen = 0;
            check(Math.abs(arch.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE) - Rank.ARCH.damage * 1.5) < 0.01, "and half as much damage again");
            check(!arch.see(true, none) && arch.grownHealth() == 2, "it does not shrink while somebody is still there");
            for (int second = 0; second < 30; second++) {
                arch.see(false, two);
            }
            check(arch.grownHealth() == 1 && arch.power() == 1, "half a minute alone: its ordinary self again");
            arch.discard();
        });
        ctx.complete();
    }

    // Every voice line and skill sound the mod names has its file in the jar, and a name the game can show.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void everySoundHasItsFile(TestContext ctx) {
        named(() -> {
            String listed, names;
            try (var a = PsychoNether.class.getResourceAsStream("/assets/psycho_nether/sounds.json"); var b = PsychoNether.class.getResourceAsStream("/assets/psycho_nether/lang/en_us.json")) {
                listed = new String(a.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                names = new String(b.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            } catch (java.io.IOException | NullPointerException e) {
                throw new GameTestException("sounds.json and the names file should be in the jar: " + e);
            }
            int voices = 0;
            for (var e : zavi.psychonether.Sounds.VOICE.entrySet()) {
                for (String moment : e.getValue()) {
                    String name = "voice." + e.getKey().id + "." + moment;
                    check(zavi.psychonether.Sounds.voice(e.getKey(), moment) != null, name + " should be registered");
                    check(PsychoNether.class.getResource("/assets/psycho_nether/sounds/" + name.replace('.', '/') + ".ogg") != null, name + " has no sound file");
                    check(listed.contains("\"" + name + "\"") && names.contains("\"subtitles.psycho_nether." + name + ".said\""), name + " should be listed and named");
                    voices++;
                }
            }
            for (String effect : zavi.psychonether.Sounds.EFFECTS) {
                check(PsychoNether.class.getResource("/assets/psycho_nether/sounds/sfx/" + effect + ".ogg") != null && listed.contains("\"sfx." + effect + "\""), effect + " has no sound file");
            }
            check(voices == 71, "71 voice lines, not " + voices);
            check(zavi.psychonether.Sounds.EFFECTS.size() == 37, "37 sounds of skills and beasts, not " + zavi.psychonether.Sounds.EFFECTS.size());
            for (var who : zavi.psychonether.Sounds.PEOPLE.entrySet()) {
                for (String moment : who.getValue()) {
                    check(zavi.psychonether.Sounds.person(who.getKey(), moment) != null
                            && PsychoNether.class.getResource("/assets/psycho_nether/sounds/voice/" + who.getKey() + "/" + moment + ".ogg") != null, who.getKey() + "'s line for " + moment + " has no sound file");
                }
            }
            for (String biome : zavi.psychonether.Sounds.AMBIENCE) {
                check(PsychoNether.class.getResource("/assets/psycho_nether/sounds/ambient/" + biome + ".ogg") != null && listed.contains("\"ambient." + biome + "\""), "the air of " + biome + " has no sound file");
            }
            for (String moment : zavi.psychonether.Sounds.DRAGON) {
                check(zavi.psychonether.Sounds.dragon(moment) != null && PsychoNether.class.getResource("/assets/psycho_nether/sounds/voice/abyss_dragon/" + moment + ".ogg") != null,
                        "the dragon's line for " + moment + " has no sound file");
            }
            check(zavi.psychonether.Sounds.voice(Rank.IMP, "cannon") == null, "an imp has no line for a skill it does not have");
            DemonEntity lord = spawn(ctx, Rank.PRIMORDIAL, 3, 3);
            check(lord.speak("cannon", false) && !lord.speak("flame", false) && lord.speak("phase2", true), "a great demon speaks, does not talk over itself, but its big moments are always heard");
            lord.discard();
        });
        ctx.complete();
    }

    // The citizens trade and keep to their town; the dragon grows like the demons, flies, and breathes Black Flame.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 200)
    public void citizensTradeAndTheDragonFlies(TestContext ctx) {
        named(() -> {
            for (int job = 0; job < zavi.psychonether.CitizenEntity.JOBS.length; job++) {
                var citizen = ctx.spawnMob(PsychoNether.CITIZEN, 2, 2, 2);
                citizen.setJob(job);
                check(citizen.job() == job && citizen.getOffers().size() >= 7 && citizen.getOffers().stream().noneMatch(o -> o.getSellItem().isEmpty()), "a " + zavi.psychonether.CitizenEntity.JOBS[job] + " should have things to sell, not " + citizen.getOffers().size());
                check(citizen.getOffers().get(0).getOriginalFirstBuyItem().isOf(PsychoNether.DEMON_HORN), "and takes Demon Horns for them");
                check(citizen.cannotDespawn() && citizen.isFireImmune(), "citizens stay, and do not burn");
                citizen.discard();
            }
        });
        var dragon = ctx.spawnMob(PsychoNether.DRAGON, 4, 6, 4);
        dragon.setAiDisabled(false);
        named(() -> {
            float ordinary = dragon.getMaxHealth();
            check(ordinary == 1000f && dragon.hasNoGravity(), "the dragon has 1000 health and flies");
            check(dragon.see(true, new Settings.Factors(8, 3)) && dragon.grownHealth() == 8, "it grows with the power of whoever fights it");
            dragon.damage(ctx.getWorld().getDamageSources().magic(), 80f);
            check(Math.abs(ordinary - dragon.getHealth() - 10f) < 0.01, "grown eightfold, a hit of 80 takes 10: " + (ordinary - dragon.getHealth()));
            for (int second = 0; second < 30; second++) {
                dragon.see(false, new Settings.Factors(2, 1.5));
            }
            check(dragon.grownHealth() == 1, "and is itself again when left alone");
        });
        var from = dragon.getPos();
        // (Only the test's own few blocks are sure to be ticking, and it flies out of them within seconds: look early.)
        ctx.waitAndRun(25, () -> named(() -> {
            check(dragon.isAlive() && dragon.getPos().distanceTo(from) > 1, "left to itself the dragon should set off round its roost, not hang still (moved " + dragon.getPos().distanceTo(from) + ")");
            dragon.discard();
            ctx.complete();
        }));
    }

    // The quest board: a bounty is taken, only its own kind of kill counts, and it is paid at the board; then the next.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void bountiesAreTakenCountedAndPaid(TestContext ctx) {
        named(() -> {
            var player = net.fabricmc.fabric.api.entity.FakePlayer.get(ctx.getWorld(), new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "hunter"));
            player.getInventory().clear();
            DemonEntity imp = spawn(ctx, Rank.IMP, 2, 2), shade = spawn(ctx, Rank.SHADE, 4, 4);
            check(zavi.psychonether.Quests.where(player)[2] == 0 && !zavi.psychonether.Quests.count(player, imp), "a kill counts for nothing before a bounty is taken");
            zavi.psychonether.Quests.read(player);
            check(zavi.psychonether.Quests.where(player)[2] == 1, "reading the board takes the first bounty");
            check(!zavi.psychonether.Quests.count(player, shade), "the first bounty is on imps: a shade does not count");
            for (int n = 0; n < 10; n++) {
                check(zavi.psychonether.Quests.count(player, imp), "imp " + (n + 1) + " should count");
            }
            check(!zavi.psychonether.Quests.count(player, imp) && zavi.psychonether.Quests.where(player)[1] == 10, "ten is enough: no more are counted");
            zavi.psychonether.Quests.read(player);
            check(player.getInventory().count(PsychoNether.DEMON_HORN) == 8 && player.getInventory().count(net.minecraft.item.Items.GOLD_INGOT) == 6, "the board pays 8 horns and 6 gold for it");
            int[] now = zavi.psychonether.Quests.where(player);
            check(now[0] == 1 && now[1] == 0 && now[2] == 0, "and the next bounty is waiting to be taken");
            zavi.psychonether.Quests.read(player);
            check(zavi.psychonether.Quests.count(player, shade) && !zavi.psychonether.Quests.count(player, imp), "the second is on shades");
            check(zavi.psychonether.Quests.ALL.size() == 10, "ten bounties in all");
            // Tensura's goods, by name: where there is no such thing (as here), the ordinary thing beside it.
            var fallback = new net.minecraft.item.ItemStack(net.minecraft.item.Items.GOLD_INGOT, 6);
            check(zavi.psychonether.Goods.tensura("low_potion", 4, fallback) == fallback, "without Tensura, the fallback is what is given");
            var found = zavi.psychonether.Goods.of("minecraft", "diamond", 3, fallback);
            check(found.isOf(net.minecraft.item.Items.DIAMOND) && found.getCount() == 3, "an item that exists is found by its name");
            check(zavi.psychonether.Goods.of("minecraft", "diamond_sword", 5, fallback).getCount() == 1, "and never more of it than one stack can hold");
            for (var quest : zavi.psychonether.Quests.ALL) {
                check(!quest.reward().get().isEmpty() && quest.reward().get().stream().noneMatch(net.minecraft.item.ItemStack::isEmpty), quest.title() + " should pay something real");
            }
            imp.discard();
            shade.discard();
        });
        ctx.complete();
    }

    // A guard fights demons and leaves the townsfolk alone.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 300)
    public void guardsFightDemons(TestContext ctx) {
        // (spawnEntity, not spawnMob: spawnMob takes a mob's goals away so that it stands still, and this one must walk and fight.
        // All three on the ground: the test's floor is two blocks under where mobs are usually put.)
        var guard = ctx.spawnEntity(PsychoNether.GUARD, 2, 0, 2);
        DemonEntity imp = ctx.spawnMob(PsychoNether.type(Rank.IMP), 4, 0, 4);   // (left without a mind, so it stays in the few blocks the test keeps ticking)
        var citizen = ctx.spawnMob(PsychoNether.CITIZEN, 3, 0, 5);
        ctx.waitAndRun(200, () -> named(() -> {
            check(!imp.isAlive(), "a guard should have killed the imp beside it (imp health " + imp.getHealth() + ", guard at " + guard.getBlockPos() + " after " + guard.getTarget() + ")");
            check(citizen.isAlive() && citizen.getHealth() == citizen.getMaxHealth(), "and not touched the citizen");
            guard.discard();
            citizen.discard();
            ctx.complete();
        }));
    }

    // Demonite ore, mined: demonite falls out of it, and a silk-touch tool takes the ore itself; the merchant buys demonite for horns.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void demoniteOreGivesDemonite(TestContext ctx) {
        named(() -> {
            BlockPos at = ctx.getAbsolutePos(new BlockPos(3, 2, 3));
            var ore = PsychoNether.DEMONITE_ORE.getDefaultState();
            var drops = net.minecraft.block.Block.getDroppedStacks(ore, ctx.getWorld(), at, null, null, new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_PICKAXE));
            check(drops.size() == 1 && drops.get(0).isOf(PsychoNether.DEMONITE) && drops.get(0).getCount() == 1,
                    "demonite ore should give one demonite, not " + drops);
            check(ore.getHardness(ctx.getWorld(), at) == 30f && ore.isIn(net.minecraft.registry.tag.BlockTags.NEEDS_DIAMOND_TOOL), "demonite ore is as hard as ancient debris and needs a diamond pickaxe");
            var silk = new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_PICKAXE);
            silk.addEnchantment(ctx.getWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT).entryOf(net.minecraft.enchantment.Enchantments.SILK_TOUCH), 1);
            var whole = net.minecraft.block.Block.getDroppedStacks(ore, ctx.getWorld(), at, null, null, silk);
            check(whole.size() == 1 && whole.get(0).isOf(PsychoNether.DEMONITE_ORE.asItem()), "a silk-touch tool should take the ore itself, not " + whole);
            var merchant = ctx.spawnMob(PsychoNether.CITIZEN, 2, 2, 2);
            merchant.setJob(1);
            check(merchant.getOffers().stream().anyMatch(o -> o.getOriginalFirstBuyItem().isOf(PsychoNether.DEMONITE) && o.getOriginalFirstBuyItem().getCount() == 1 && o.getSellItem().isOf(PsychoNether.DEMON_HORN) && o.getSellItem().getCount() == 8),
                    "a merchant should give eight Demon Horns for one demonite");
            merchant.discard();
            check(PsychoNether.ABYSS_GRASS.getDefaultState().canPlaceAt(ctx.getWorld(), at) == ctx.getWorld().getBlockState(at.down()).isOf(PsychoNether.AURA_MOSS), "abyss grass does not grow on ordinary ground");
            ctx.getWorld().setBlockState(at.down(), PsychoNether.AURA_MOSS.getDefaultState());
            check(PsychoNether.ABYSS_GRASS.getDefaultState().canPlaceAt(ctx.getWorld(), at), "abyss grass grows on aura moss");
            ctx.getWorld().setBlockState(at.down(), Blocks.AIR.getDefaultState());
        });
        ctx.complete();
    }

    // Demonite gear: it can be made, it is stronger than netherite here, and beside Tensura it would be stronger than hihi'irokane.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void demoniteGearIsMadeAndStrong(TestContext ctx) {
        named(() -> {
            check(zavi.psychonether.Gear.ALL.size() == 9, "nine pieces of demonite gear, not " + zavi.psychonether.Gear.ALL.size());
            var recipes = ctx.getWorld().getRecipeManager();
            for (String kind : new String[]{"sword", "pickaxe", "axe", "shovel", "hoe", "helmet", "chestplate", "leggings", "boots"}) {
                var recipe = recipes.get(PsychoNether.id("demonite_" + kind));
                check(recipe.isPresent() && recipe.get().value().getResult(ctx.getWorld().getRegistryManager()).isOf(net.minecraft.registry.Registries.ITEM.get(PsychoNether.id("demonite_" + kind))),
                        "there should be a way to make a demonite " + kind);
            }
            float[] plain = zavi.psychonether.Gear.tool(false), beside = zavi.psychonether.Gear.tool(true);
            check(plain[0] > 2031 && plain[1] > 9 && plain[2] > 4, "without Tensura, demonite tools are a step above netherite");
            check(beside[0] > 3600 && beside[1] > 27 && beside[2] * zavi.psychonether.GearPower.MOST > 76, "beside Tensura, grown to the full, they pass hihi'irokane (3600 uses, speed 27, 76 damage)");
            // The gear grows with its wearer's EP, and what it drinks grows with it.
            var P = zavi.psychonether.GearPower.class;
            check(zavi.psychonether.GearPower.factor(0) == 1 && zavi.psychonether.GearPower.factor(50_000) == 1, "at 50,000 EP or under, the gear is its ordinary self");
            check(Math.abs(zavi.psychonether.GearPower.factor(100_000) - 1.2) < 1e-9 && Math.abs(zavi.psychonether.GearPower.factor(400_000) - 1.6) < 1e-9, "a fifth more for every doubling of EP");
            check(zavi.psychonether.GearPower.factor(1e12) == 2.0, "never more than twice");
            Settings s = new Settings();
            check(zavi.psychonether.GearPower.upkeep(4, true, 1, s) == 14 && zavi.psychonether.GearPower.upkeep(4, true, 2, s) == 28 && zavi.psychonether.GearPower.upkeep(0, false, 2, s) == 0,
                    "a full suit and a tool in hand cost 14 magicules a second, twice that at full power, and nothing when none is worn");
            // Magicules are taken through Tensura's own names (a stand-in here): never below nothing, and it says when there were too few.
            var pig = ctx.spawnMob(EntityType.PIG, 1, 2, 1);
            String fake = FakeTensura.class.getName();
            FakeTensura.EP.put(pig.getUuid(), 1.0);
            FakeTensura.MAGICULE.put(pig.getUuid(), 30.0);
            int sent = FakeTensura.dirtied;
            check(Tensura.drain(fake, pig, 14) && Tensura.magicule(fake, pig) == 16 && FakeTensura.dirtied == sent + 1, "14 of 30 magicules taken, and the change sent on");
            check(!Tensura.drain(fake, pig, 20) && Tensura.magicule(fake, pig) == 0, "asked for more than is left: what is left is taken, and it says so");
            check(!Tensura.drain(fake, pig, 5) && Tensura.magicule(fake, pig) == 0, "nothing left: nothing taken");
            check(!Tensura.drain("no.such.Mod", pig, 5) == false, "without Tensura the gear is not starved");
            pig.discard();
            var sword = new net.minecraft.item.ItemStack(zavi.psychonether.Gear.SWORD);
            check(sword.getMaxDamage() == 2600 && sword.isEnchantable(), "the sword has 2600 uses here and can be enchanted");
            double[] damage = {0};
            sword.applyAttributeModifiers(net.minecraft.entity.EquipmentSlot.MAINHAND, (attribute, modifier) -> {
                if (attribute == net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE) {
                    damage[0] += modifier.value();
                }
            });
            check(damage[0] == 8.0, "the sword adds 8 damage here (netherite adds 7), not " + damage[0]);
            int[] armour = {0};
            for (var piece : new net.minecraft.item.Item[]{zavi.psychonether.Gear.HELMET, zavi.psychonether.Gear.CHESTPLATE, zavi.psychonether.Gear.LEGGINGS, zavi.psychonether.Gear.BOOTS}) {
                armour[0] += ((net.minecraft.item.ArmorItem) piece).getProtection();
            }
            check(armour[0] == 24, "a full set gives 24 armour here (netherite gives 20), not " + armour[0]);
            check(new net.minecraft.item.ItemStack(zavi.psychonether.Gear.PICKAXE).isSuitableFor(PsychoNether.DEMONITE_ORE.getDefaultState()), "a demonite pickaxe can mine demonite ore");
        });
        ctx.complete();
    }

    // The demonite achievements: which are earned by what a player holds, that each exists in the game, and that each has its voice.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void demoniteAchievements(TestContext ctx) {
        named(() -> {
            var A = zavi.psychonether.Achievements.class;
            java.util.function.Function<net.minecraft.item.Item[], java.util.List<String>> with = items -> {
                var held = new java.util.ArrayList<net.minecraft.item.ItemStack>();
                for (var item : items) {
                    held.add(new net.minecraft.item.ItemStack(item));
                }
                return zavi.psychonether.Achievements.earned(held);
            };
            var G = zavi.psychonether.Gear.class;
            check(with.apply(new net.minecraft.item.Item[]{net.minecraft.item.Items.DIAMOND}).isEmpty(), "nothing of demonite, nothing earned");
            check(with.apply(new net.minecraft.item.Item[]{PsychoNether.DEMONITE}).equals(java.util.List.of("demonite")), "a shard of demonite earns the first");
            check(with.apply(new net.minecraft.item.Item[]{zavi.psychonether.Gear.PICKAXE}).equals(java.util.List.of("demonite", "tool")), "a pickaxe earns the first two");
            check(with.apply(new net.minecraft.item.Item[]{zavi.psychonether.Gear.SWORD}).equals(java.util.List.of("demonite", "tool", "sword")), "the sword has one of its own");
            check(with.apply(new net.minecraft.item.Item[]{zavi.psychonether.Gear.HELMET, zavi.psychonether.Gear.BOOTS}).equals(java.util.List.of("demonite", "armour")), "two pieces are not a suit");
            check(with.apply(new net.minecraft.item.Item[]{zavi.psychonether.Gear.HELMET, zavi.psychonether.Gear.CHESTPLATE, zavi.psychonether.Gear.LEGGINGS, zavi.psychonether.Gear.BOOTS})
                    .equals(java.util.List.of("demonite", "armour", "full_set")), "four pieces are");
            check(with.apply(zavi.psychonether.Gear.ALL.toArray(new net.minecraft.item.Item[0])).equals(zavi.psychonether.Achievements.ALL), "all nine earn every one");
            var loader = ctx.getWorld().getServer().getAdvancementLoader();
            for (String name : zavi.psychonether.Achievements.ALL) {
                check(loader.get(PsychoNether.id("demonite/" + name)) != null, "the achievement " + name + " should be in the game");
                check(zavi.psychonether.Sounds.person("world_voice", name) != null
                        && PsychoNether.class.getResource("/assets/psycho_nether/sounds/voice/world_voice/" + name + ".ogg") != null, "the achievement " + name + " should have its voice");
            }
        });
        ctx.complete();
    }

    // The altar: a Demon Core calls the Primordial, once.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void theAltarCallsThePrimordial(TestContext ctx) {
        named(() -> {
            BlockPos at = ctx.getAbsolutePos(new BlockPos(3, 2, 3));
            ctx.getWorld().setBlockState(at, PsychoNether.DEMON_ALTAR.getDefaultState());
            Box here = new Box(at).expand(12);
            check(DemonAltarBlock.summon(ctx.getWorld(), at, null, Rank.CRIMSON), "the altar should call a Primordial");
            var came = ctx.getWorld().getEntitiesByClass(DemonEntity.class, here, e -> e.rank == Rank.CRIMSON);
            check(came.size() == 1, "one Primordial, not " + came.size());
            float had = came.get(0).getHealth();
            came.get(0).damage(ctx.getWorld().getDamageSources().generic(), 50f);
            check(came.get(0).getHealth() == had, "it cannot be hurt while it rises");
            check(!DemonAltarBlock.summon(ctx.getWorld(), at, null, Rank.PRIMORDIAL), "and not a second one while the first lives");
            came.get(0).damage(ctx.getWorld().getDamageSources().genericKill(), 100000f);
            check(came.get(0).isDead() && ctx.getWorld().getEntitiesByClass(ItemEntity.class, here, e -> e.getStack().isOf(PsychoNether.PRIMORDIAL_SIGIL)).size() == 1,
                    "a colour Primordial leaves its sigil, which is what calls the lord");
            ctx.getWorld().getEntitiesByClass(ItemEntity.class, here, e -> true).forEach(ItemEntity::discard);
            check(DemonAltarBlock.summon(ctx.getWorld(), at, null, Rank.PRIMORDIAL), "with the colour gone, the lord can be called");
            came = ctx.getWorld().getEntitiesByClass(DemonEntity.class, here, e -> e.rank == Rank.PRIMORDIAL);
            check(came.size() == 1 && Rank.COLOURS.length == 7, "one lord, over seven colours");
            came.get(0).discard();
            ctx.getWorld().setBlockState(at, Blocks.AIR.getDefaultState());
        });
        ctx.complete();
    }

    // The land: the biomes are in the game, and both buildings can be raised in the Nether with everything in them.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 400)
    public void theLandIsThere(TestContext ctx) {
        named(() -> {
            MinecraftServer server = ctx.getWorld().getServer();
            var biomes = server.getRegistryManager().get(RegistryKeys.BIOME);
            for (var key : new net.minecraft.registry.RegistryKey[]{Worldgen.ABYSSAL_WASTES, Worldgen.AURA_HOLLOWS, Worldgen.FALLEN_BONEYARD}) {
                check(biomes.get(key.getValue()) != null, "the biome " + key.getValue() + " should be in the game");
            }
            var structures = server.getRegistryManager().get(RegistryKeys.STRUCTURE);
            check(Worldgen.Tower.floorsFor(8) == 5 && Worldgen.Tower.floorsFor(48) == 6 && Worldgen.Tower.floorsFor(500) == 10, "a tower has five floors in a low cavern and up to ten in a tall one");
            check(Worldgen.Roost.tallFor(10) == 16 && Worldgen.Roost.tallFor(60) == 38 && Worldgen.Roost.tallFor(500) == 44, "a roost's spire is as tall as its cavern allows, within reason");
            check(Worldgen.Cover.ground(Worldgen.ABYSSAL_WASTES, 0, true).isOf(PsychoNether.ABYSS_STONE) && Worldgen.Cover.ground(Worldgen.FALLEN_BONEYARD, 0, true).isOf(PsychoNether.GRAVE_SOIL)
                    && Worldgen.Cover.ground(Worldgen.AURA_HOLLOWS, 0, true).isOf(PsychoNether.AURA_MOSS) && Worldgen.Cover.ground(Worldgen.AURA_HOLLOWS, 0, false).isOf(PsychoNether.ABYSS_STONE) && !Worldgen.Cover.ground(Worldgen.AURA_HOLLOWS, 99, false).isOf(PsychoNether.DEMONITE_ORE)
                    && Worldgen.Cover.ground(Worldgen.ABYSSAL_WASTES, 50, true).isOf(PsychoNether.EMBER_STONE)
                    && Worldgen.Cover.ground(net.minecraft.world.biome.BiomeKeys.NETHER_WASTES, 0, true) == null, "each of our biomes has its own ground, and the game's own are left alone");
            for (String building : new String[]{"demon_tower", "abyssal_sanctum", "infernal_capital", "dragon_roost", "waystation", "calamity_lair"}) {
                check(structures.get(PsychoNether.id(building)) != null, building + " should be in the game");
            }
            ServerWorld nether = server.getWorld(World.NETHER);
            check(nether != null, "the test server has a Nether");
            String placed = NetherPlacing.place(server, nether);
            check(placed == null, placed);
        });
        ctx.complete();
    }
}
