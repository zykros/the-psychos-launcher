package zavi.livingarmor.test;

import io.github.manasmods.manascore.network.api.util.Changeable;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Formations;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.legion.RoleMind;
import zavi.livingarmor.legion.Stats;

import java.util.List;

import static zavi.livingarmor.test.Kit.*;
import static zavi.livingarmor.test.LegionTests.pack;
import static zavi.livingarmor.test.OrderTests.owner;

/** What the roles do, what a veteran gains, and where a formation puts everyone. */
public class RoleTests implements FabricGameTest {
    private static Construct raise(ServerPlayer p, Item[] suit, Item weapon, Item off, Construct.Role role) {
        List<Construct> had = List.copyOf(Legion.state(p.getServer()).of(p.getUUID()));
        check(Legion.raise(p, pack(p, suit, weapon, off)) == Legion.Raised.OK, "raised");
        Construct c = null;
        for (Construct one : Legion.state(p.getServer()).of(p.getUUID())) {
            if (!had.contains(one)) {
                c = one;
            }
        }
        check(c != null, "the new construct is in the legion");
        if (role != Construct.Role.NONE) {
            check(Orders.give(p, List.of(c.id), Orders.Command.ROLE, null, null, role.ordinal()).obeyed() == 1, "made a " + role);
        }
        return c;
    }

    private static Zombie zombie(GameTestHelper ctx, int x, int z, boolean mind) {
        Zombie zombie = mind ? ctx.spawn(EntityType.ZOMBIE, x, 2, z) : ctx.spawnWithNoFreeWill(EntityType.ZOMBIE, x, 2, z);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        return zombie;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void guardiansAndShields(GameTestHelper ctx) {
        Config.RoleNumbers n = Config.get().roles;
        double block = n.shieldBlockPercent, guardianBlock = n.guardianShieldBlockPercent, evade = n.duelistEvadePercent;
        ServerPlayer p = owner(ctx, "Warden", 40, Stage.DREAD, 40000, 100000);
        ServerPlayer young = owner(ctx, "Novice", 41, Stage.ENCHANTED, 6000, 14000);
        Construct early = OrderTests.raise(young, IRON, null);
        check(Orders.give(young, List.of(early.id), Orders.Command.ROLE, null, null, Construct.Role.GUARDIAN.ordinal()).obeyed() == 0 && early.role == Construct.Role.NONE,
                "roles are not for an Enchanted Armor yet");
        try {
            n.shieldBlockPercent = 0;
            n.guardianShieldBlockPercent = 0;
            Construct g = raise(p, IRON, Items.IRON_SWORD, Items.SHIELD, Construct.Role.GUARDIAN);
            ConstructEntity guardian = Legion.body(g.id);
            Stats plain = Stats.of(g.gear, Stage.DREAD, Construct.Role.NONE, 0), as = Stats.of(g, Stage.DREAD);
            check(as.health() > plain.health() && as.speed() < plain.speed(), "a Guardian is sturdier and slower than the same armor without a role");
            Zombie foe = zombie(ctx, 6, 6, false);
            DamageSource blow = ctx.getLevel().damageSources().mobAttack(foe);
            guardian.teleportTo(p.getX() + 1, p.getY(), p.getZ());
            float health = guardian.getHealth();
            Changeable<Float> amount = Changeable.of(10f);
            RoleMind.shield(p, blow, amount);
            check(near(amount.get(), 7), "a Guardian beside its owner takes three tenths of a blow on them: " + amount.get());
            check(guardian.getHealth() < health && g.defended == 1, "on its own health, and it is counted: " + guardian.getHealth());
            guardian.invulnerableTime = 0;
            ServerPlayer stranger = player(ctx, "Stranger", 42, 4, 5);
            amount = Changeable.of(10f);
            RoleMind.shield(stranger, blow, amount);
            check(near(amount.get(), 10), "it does not stand in for a stranger");
            check(Orders.give(p, List.of(g.id), Orders.Command.ASSIST, ctx.spawn(EntityType.VILLAGER, 3, 2, 5), null, 0).obeyed() == 1, "told to guard a villager");
            var villager = ctx.getLevel().getEntity(g.ward);
            guardian.teleportTo(villager.getX() + 1, villager.getY(), villager.getZ());
            amount = Changeable.of(10f);
            RoleMind.shield((net.minecraft.world.entity.LivingEntity) villager, blow, amount);
            check(near(amount.get(), 7), "it stands in for the one it guards: " + amount.get());
            guardian.teleportTo(p.getX() + 20, p.getY(), p.getZ());
            amount = Changeable.of(10f);
            RoleMind.shield(p, blow, amount);
            check(near(amount.get(), 10), "from twenty blocks off it can do nothing");

            // a shield
            guardian.teleportTo(p.getX() + 1, p.getY(), p.getZ());
            guardian.setYBodyRot(0);
            foe.teleportTo(guardian.getX(), guardian.getY(), guardian.getZ() + 2);   // straight ahead of a body facing south
            n.guardianShieldBlockPercent = 100;
            guardian.invulnerableTime = 0;
            health = guardian.getHealth();
            int wear = guardian.getOffhandItem().getDamageValue();
            check(!guardian.hurt(blow, 6f) && guardian.getHealth() == health, "a blow from the front is turned on its shield");
            check(guardian.getOffhandItem().getDamageValue() > wear, "which wears the shield");
            foe.teleportTo(guardian.getX(), guardian.getY(), guardian.getZ() - 2);
            check(guardian.hurt(blow, 6f) && guardian.getHealth() < health, "a blow from behind is not");

            // a duelist
            n.duelistEvadePercent = 100;
            Construct d = raise(p, LEATHER, Items.IRON_SWORD, null, Construct.Role.DUELIST);
            ConstructEntity duelist = Legion.body(d.id);
            health = duelist.getHealth();
            check(!duelist.hurt(blow, 6f) && duelist.getHealth() == health, "a Duelist slips a blow struck by hand");
            boolean landed = duelist.hurt(ctx.getLevel().damageSources().magic(), 2f);
            check(landed, "but not what is not struck by hand: " + health + " to " + duelist.getHealth() + " inv " + duelist.invulnerableTime + " alive " + duelist.isAlive());
            check(duelist.leash() > guardian.leash(), "and chases further than the rest");

            // a sentinel at its post
            Construct s = raise(p, IRON, Items.IRON_SWORD, null, Construct.Role.SENTINEL);
            ConstructEntity sentinel = Legion.body(s.id);
            Orders.give(p, List.of(s.id), Orders.Command.HOLD, null, sentinel.blockPosition(), 0);
            guardian.teleportTo(sentinel.getX() + 20, sentinel.getY(), sentinel.getZ());   // too far to stand in for it
            sentinel.invulnerableTime = 0;
            guardian.invulnerableTime = 0;
            n.guardianShieldBlockPercent = 0;
            float a = sentinel.getHealth(), b = guardian.getHealth();
            sentinel.hurt(ctx.getLevel().damageSources().magic(), 10f);
            guardian.hurt(ctx.getLevel().damageSources().magic(), 10f);
            check(near(a - sentinel.getHealth(), (b - guardian.getHealth()) * n.sentinelPostDamage), "a Sentinel at its post takes less: " + (a - sentinel.getHealth()) + " against " + (b - guardian.getHealth()));
        } finally {
            n.shieldBlockPercent = block;
            n.guardianShieldBlockPercent = guardianBlock;
            n.duelistEvadePercent = evade;
        }
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void vanguardsAndSpells(GameTestHelper ctx) {
        Config.RoleNumbers n = Config.get().roles;
        ServerPlayer p = owner(ctx, "Marshal", 43, Stage.LORD, 150000, 300000);
        Construct v = raise(p, IRON, Items.IRON_SWORD, null, Construct.Role.VANGUARD);
        ConstructEntity vanguard = Legion.body(v.id);
        Zombie foe = zombie(ctx, 5, 5, true);
        foe.setTarget(p);
        check(RoleMind.taunt(vanguard) == 1 && foe.getTarget() == vanguard, "a Vanguard draws onto itself what is after its owner");
        check(RoleMind.taunt(vanguard) == 0, "once is enough");

        // the Spellbound Armor: dearer, with a bigger reserve
        Construct sp = raise(p, IRON, null, null, Construct.Role.NONE);
        Stats plain = Stats.of(sp, Stage.LORD);
        check(Orders.give(p, List.of(sp.id), Orders.Command.SPELL, null, null, -1).obeyed() == 0, "only a Spellbound Armor has a spell");
        check(Orders.give(p, List.of(sp.id), Orders.Command.ROLE, null, null, Construct.Role.SPELLBOUND.ordinal()).obeyed() == 1, "made Spellbound");
        Stats spell = Stats.of(sp, Stage.LORD);
        check(spell.capacity() > plain.capacity() && spell.reserve() > plain.reserve() * 2, "a Spellbound Armor takes more command and holds more magicules");
        ConstructEntity caster = Legion.body(sp.id);
        sp.reserve = spell.reserve();
        foe.setNoAi(true);
        check(RoleMind.ranged(caster), "with its bolt it fights from afar");
        float health = foe.getHealth();
        double reserve = sp.reserve;
        check(RoleMind.loose(caster, foe) && foe.getHealth() < health, "its bolt harms its foe: " + foe.getHealth());
        check(near(sp.reserve, reserve - n.boltReserve), "and is paid for from its own reserve: " + sp.reserve);
        check(!RoleMind.loose(caster, foe), "not twice in a breath");
        sp.reserve = 1;
        check(!RoleMind.ranged(caster), "with nothing left to cast with, it fights by hand");
        sp.reserve = spell.reserve();

        check(Orders.give(p, List.of(sp.id), Orders.Command.SPELL, null, null, 1).obeyed() == 1 && sp.spell.equals("ward"), "given the ward");
        sp.lastFight = -1000;
        check(!RoleMind.cast(caster), "with nobody fighting, no ward is cast");
        caster.setTarget(foe);
        check(RoleMind.cast(caster) && vanguard.hasEffect(MobEffects.DAMAGE_RESISTANCE) && p.hasEffect(MobEffects.DAMAGE_RESISTANCE), "in a fight it wards its owner and its fellows");
        check(!foe.hasEffect(MobEffects.DAMAGE_RESISTANCE), "and nobody else");

        check(Orders.give(p, List.of(sp.id), Orders.Command.SPELL, null, null, 2).obeyed() == 1 && sp.spell.equals("mend"), "given the mending");
        check(!RoleMind.cast(caster), "with nobody hurt, nothing is mended");
        vanguard.setHealth(vanguard.getMaxHealth() * 0.4f);
        health = vanguard.getHealth();
        check(RoleMind.cast(caster) && near(vanguard.getHealth(), health + vanguard.getMaxHealth() * n.mendPercent / 100), "it mends a hurt fellow: " + vanguard.getHealth());
        check(Orders.give(p, List.of(sp.id), Orders.Command.SPELL, null, null, 7).obeyed() == 0, "a spell that does not exist cannot be given");
        foe.discard();
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
    public void archers(GameTestHelper ctx) {
        ServerPlayer p = owner(ctx, "Fletcher", 44, Stage.DREAD, 40000, 100000);
        Vec3 corner = ctx.absoluteVec(new Vec3(1.5, 2, 1.5));
        p.setPos(corner.x, corner.y, corner.z);
        Construct m = raise(p, LEATHER, Items.BOW, null, Construct.Role.MARKSMAN);
        ConstructEntity archer = Legion.body(m.id);
        archer.teleportTo(p.getX(), p.getY(), p.getZ());
        Zombie foe = zombie(ctx, 6, 6, false);
        check(RoleMind.ranged(archer), "one with a bow fights from afar");
        check(RoleMind.clearShot(archer, foe), "with nothing in the way it may shoot");
        Construct other = raise(p, IRON, Items.IRON_SWORD, null, Construct.Role.NONE);
        ConstructEntity fellow = Legion.body(other.id);
        Orders.give(p, List.of(other.id), Orders.Command.PASSIVE, null, null, 0);
        Vec3 between = archer.position().lerp(foe.position(), 0.5);
        fellow.teleportTo(between.x, between.y, between.z);
        check(!RoleMind.clearShot(archer, foe), "it does not shoot through a fellow: " + archer.position() + " " + fellow.position() + " " + foe.position() + " " + archer.sameSide(fellow));
        fellow.teleportTo(archer.getX(), archer.getY(), archer.getZ() + 5);
        int wear = archer.getMainHandItem().getDamageValue();
        Orders.give(p, List.of(m.id), Orders.Command.FOCUS, foe, null, 0);
        float health = foe.getHealth();
        ctx.succeedWhen(() -> {
            check(foe.getHealth() < health || !foe.isAlive(), "its arrows reach the foe");
            check(archer.getMainHandItem().getDamageValue() > wear, "and its bow wears");
            check(m.dealt > 0, "and what they do is counted as its own");
            check(archer.distanceTo(foe) > 2.5 || !foe.isAlive(), "and it has not walked up to it: " + archer.distanceTo(foe));
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void formationsAndVeterans(GameTestHelper ctx) {
        ServerPlayer young = owner(ctx, "Recruit", 45, Stage.LIVING, 600, 1200);
        Construct only = OrderTests.raise(young, IRON, null);
        check(Formations.unlocked(Stage.LIVING) == 0 && Formations.unlocked(Stage.ENCHANTED) == 3 && Formations.unlocked(Stage.DREAD) == 6, "formations come with the stages");
        check(Orders.give(young, List.of(), Orders.Command.FORMATION, null, null, 1).obeyed() == 0, "a first-stage spirit has none");

        ServerPlayer p = owner(ctx, "General", 46, Stage.DREAD, 40000, 100000);
        p.setPos(p.getX(), p.getY(), p.getZ() - 2);   // room in front inside the test's own ground
        p.setYRot(0);   // facing south: forward is +z
        Construct g = raise(p, IRON, Items.IRON_SWORD, Items.SHIELD, Construct.Role.GUARDIAN);
        Construct a = raise(p, IRON, Items.IRON_SWORD, null, Construct.Role.NONE);
        Construct b = raise(p, LEATHER, Items.BOW, null, Construct.Role.NONE);
        Construct r = raise(p, IRON, Items.IRON_AXE, null, Construct.Role.NONE);
        Orders.give(p, List.of(r.id), Orders.Command.RESERVE, null, null, 0);
        ConstructEntity guardian = Legion.body(g.id), melee = Legion.body(a.id), bow = Legion.body(b.id), held = Legion.body(r.id);

        Legion.second(p);
        check(guardian.formed == null && melee.formed == null, "with no formation, nobody has a place to keep: " + guardian.formed + " " + melee.formed + " " + Legion.state(p.getServer()).formation(p.getUUID()));
        check(held.formed != null && held.formed.z < p.getZ() - 5, "but one held in reserve stands well behind: " + held.formed);

        check(Orders.give(p, List.of(), Orders.Command.FORMATION, null, null, Formations.Kind.SHIELD_WALL.ordinal()).obeyed() > 0, "a Dread Armor calls a shield wall");
        Legion.second(p);
        check(guardian.formed != null && guardian.formed.z > p.getZ() + 2 && Math.abs(guardian.formed.x - p.getX()) < 0.1, "the Guardian is the wall, ahead of its owner: " + guardian.formed);
        check(melee.formed.z < p.getZ() && bow.formed.z < p.getZ(), "and the rest stand behind it");
        check(guardian.leash() <= 6, "nobody in a wall chases far");

        Orders.give(p, List.of(), Orders.Command.FORMATION, null, null, Formations.Kind.BATTLE_LINE.ordinal());
        Legion.second(p);
        check(guardian.formed.z > p.getZ() && melee.formed.z > p.getZ() && bow.formed.z < p.getZ(), "in a battle line those who strike are in front and the bow behind");
        check(guardian.formed.distanceTo(melee.formed) > 1.5, "each with room to itself");

        Orders.give(p, List.of(), Orders.Command.FORMATION, null, null, Formations.Kind.ESCORT.ordinal());
        Legion.second(p);
        for (ConstructEntity body : List.of(guardian, melee, bow)) {
            double far = body.formed.multiply(1, 0, 1).distanceTo(p.position().multiply(1, 0, 1));
            check(far > 2 && far < 3, "an escort is a ring about its owner: " + far);
        }
        check(held.formed.z < p.getZ() - 5, "and the reserve is still behind");

        Orders.give(p, List.of(), Orders.Command.FORMATION, null, null, Formations.Kind.CIRCLE.ordinal());
        Vec3 called = p.position();
        p.setPos(p.getX() + 3, p.getY(), p.getZ());
        Legion.second(p);
        double far = guardian.formed.multiply(1, 0, 1).distanceTo(called.multiply(1, 0, 1));
        check(far > 4.4 && far < 5.6, "a circle stays about where it was called, not about its owner: " + far);

        check(Formations.spots(Formations.Kind.WEDGE, 5, 0, 0).get(0)[1] > Formations.spots(Formations.Kind.WEDGE, 5, 0, 0).get(4)[1], "a wedge has its point in front");
        for (Formations.Kind kind : Formations.Kind.values()) {
            for (int count = 1; count <= 24; count++) {
                List<double[]> spots = Formations.spots(kind, count, count / 3, count / 4);
                check(kind == Formations.Kind.NONE || spots.size() == count, kind + " has a place for each of " + count + ": " + spots.size());
                for (int i = 0; i < spots.size(); i++) {
                    for (int j = i + 1; j < spots.size(); j++) {
                        check(Math.hypot(spots.get(i)[0] - spots.get(j)[0], spots.get(i)[1] - spots.get(j)[1]) > 0.9, kind + " of " + count + " stands two in one place");
                    }
                }
            }
        }

        Orders.give(p, List.of(), Orders.Command.FORMATION, null, null, 0);
        Legion.second(p);
        check(guardian.formed == null, "called off, everyone trails behind again");
        check(Formations.ground(ctx.getLevel(), p.position().add(0, 40, 0), p.getY() + 40) == null, "a place in the air is no place");

        // a veteran
        Stats fresh = Stats.of(a, Stage.DREAD);
        a.proficiency = 2500;
        Stats old = Stats.of(a, Stage.DREAD);
        check(a.rank() == 5 && a.veteran(), "long service makes a veteran");
        check(old.health() > fresh.health() && old.health() < fresh.health() * 1.15 && old.upkeep() < fresh.upkeep(), "who lives a little longer and costs a little less");
        check(near(old.damage(), fresh.damage()) && near(old.armor(), fresh.armor()), "but strikes and is armored as its equipment says");
        ctx.succeed();
    }
}
