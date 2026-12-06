package zavi.livingarmor.test;

import io.github.manasmods.manascore.network.api.util.Changeable;
import io.github.manasmods.manascore.skill.api.ManasSkill;
import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.tensura.ability.SkillHelper;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Bonus;
import zavi.livingarmor.legion.Commanders;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Dormancy;
import zavi.livingarmor.legion.Economy;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.legion.Stats;
import zavi.livingarmor.legion.Targeting;
import zavi.livingarmor.link.Link;
import zavi.livingarmor.link.Links;
import zavi.livingarmor.race.ArmorRace;
import zavi.livingarmor.race.Races;
import zavi.livingarmor.skill.ArmorSkills;
import zavi.livingarmor.skill.Domain;
import zavi.livingarmor.skill.Ultimates;

import java.util.List;

import static zavi.livingarmor.test.Kit.*;
import static zavi.livingarmor.test.LegionTests.pack;
import static zavi.livingarmor.test.OrderTests.owner;

/** The awakened paths, the Legion Commander, the two Ultimate Skills and Sovereign's Domain, beside the real Tensura. */
public class UltimateTests implements FabricGameTest {
    private static Construct raise(ServerPlayer p, Item[] suit, Item weapon, Construct.Role role) {
        List<Construct> had = List.copyOf(Legion.state(p.getServer()).of(p.getUUID()));
        Legion.Raised answer = Legion.raise(p, pack(p, suit, weapon, null));
        check(answer == Legion.Raised.OK, "raised: " + answer);
        Construct c = null;
        for (Construct one : Legion.state(p.getServer()).of(p.getUUID())) {
            if (!had.contains(one)) {
                c = one;
            }
        }
        check(c != null, "the new construct is in the legion");
        if (role != Construct.Role.NONE) {
            Orders.Answer made = Orders.give(p, List.of(c.id), Orders.Command.ROLE, null, null, role.ordinal());
            check(made.obeyed() == 1, "made a " + role + ": " + made);
        }
        c.lastFight = -100000;
        return c;
    }

    private static ManasSkillInstance teach(ServerPlayer p, ManasSkill skill, boolean mastered) {
        var skills = SkillAPI.getSkillsFrom(p);
        if (skills.getSkill(skill).isEmpty()) {
            SkillHelper.learnSkill(p, skill);
        }
        ManasSkillInstance instance = skills.getSkill(skill).orElseThrow();
        instance.setMastery(mastered ? skill.getMaxMastery() : 0);
        return instance;
    }

    private static void forgetAll(ServerPlayer p) {
        for (ManasSkill skill : List.of(ArmorSkills.ARMORER.get(), skill(Ultimates.HEPHAESTUS), skill(Ultimates.AEGIS))) {
            if (SkillAPI.getSkillsFrom(p).getSkill(skill).isPresent()) {
                SkillAPI.getSkillsFrom(p).forgetSkill(skill);
            }
        }
    }

    private static ManasSkill skill(String key) {
        return SkillAPI.getSkillRegistry().get(zavi.livingarmor.LivingArmor.id(key));
    }

    private static Stats stats(ServerPlayer p, Item[] suit, Item weapon, Stage stage) {
        Stats stats = Stats.of(Legion.chosen(p.getInventory(), pack(p, suit, weapon, null)), stage, Construct.Role.NONE, 0);
        p.getInventory().clearContent();
        return stats;
    }

    private static float loss(net.minecraft.world.entity.LivingEntity on, net.minecraft.world.damagesource.DamageSource source, float amount) {
        on.invulnerableTime = 0;
        on.setHealth(on.getMaxHealth());
        float before = on.getHealth();
        on.hurt(source, amount);
        return before - on.getHealth();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pathsAndCommander(GameTestHelper ctx) {
        Config.Paths n = Config.get().paths;
        ServerPlayer p = owner(ctx, "Pathfinder", 80, Stage.SOVEREIGN, 400000, 900000);
        forgetAll(p);
        Construct c = raise(p, IRON, Items.IRON_SWORD, Construct.Role.NONE);
        ConstructEntity body = Legion.body(c.id);
        IronGolem golem = ctx.spawnWithNoFreeWill(EntityType.IRON_GOLEM, 2, 2, 2);
        var blow = ctx.getLevel().damageSources().mobAttack(body);
        var magic = ctx.getLevel().damageSources().magic();
        float plain = loss(golem, blow, 10f), taken = loss(body, magic, 10f);
        check(plain > 0 && taken > 0, "blows land: " + plain + ", " + taken);

        // the Abyssal path: harder blows, and at the soul
        become(p, Stage.ABYSSAL);
        energy(p, 400000, 900000);
        check(near(Bonus.strike(p), n.abyssalStrikeTimes) && near(Bonus.soul(p), n.abyssalSoulPercent / 100.0), "an Abyssal Armor Sovereign's legion strikes harder, and at the soul");
        double soul = T.existence(golem).getSpiritualHealth();
        float abyssal = loss(golem, blow, 10f);
        check(near(abyssal, plain * n.abyssalStrikeTimes), "its constructs' blows are a seventh harder: " + abyssal + " against " + plain);
        check(T.existence(golem).getSpiritualHealth() < soul, "and cut at the soul, by Tensura's own rules: " + soul + " to " + T.existence(golem).getSpiritualHealth());
        check(near(loss(body, magic, 10f), taken), "but they are no harder to fell");

        // the Celestial path: a legion that is harder to fell, and a wearer kept clean
        become(p, Stage.CELESTIAL);
        energy(p, 400000, 900000);
        check(Bonus.strike(p) == 1 && Bonus.soul(p) == 0, "a Celestial Armor Sovereign's legion strikes no harder");
        float celestial = loss(body, magic, 10f);
        check(near(celestial, taken * n.celestialWardTimes), "but blows on it land lighter: " + celestial + " against " + taken);
        check(near(loss(golem, blow, 10f), plain), "and its blows are as before");
        Zombie wearer = ctx.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
        put(p, EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        check(Links.attach(p, wearer) == null, "worn");
        Link link = Links.of(wearer);
        wearer.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 0));
        wearer.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 0));
        double had = T.magicule(p);
        Links.second(link, ctx.getLevel().getServer());
        check(!wearer.hasEffect(MobEffects.WEAKNESS) && wearer.hasEffect(MobEffects.DAMAGE_BOOST), "worn, it takes a harmful effect off its wearer and leaves the good ones");
        check(T.magicule(p) < had, "for magicules");
        Links.end(link, Links.End.LEFT);
        wearer.discard();
        golem.discard();

        // the Legion Commander
        Config.Commander k = Config.get().commander;
        Construct lead = raise(p, IRON, Items.IRON_SWORD, Construct.Role.COMMANDER);
        Construct far = raise(p, LEATHER, null, Construct.Role.NONE);
        ConstructEntity commander = Legion.body(lead.id), other = Legion.body(far.id);
        double range = Stage.CELESTIAL.numbers().commandRange;
        commander.setPos(p.getX() + range - 2, p.getY(), p.getZ());
        body.setPos(p.getX() + range + 6, p.getY(), p.getZ());
        other.setPos(p.getX() + range + k.reach + 6, p.getY(), p.getZ());
        List<Construct> mine = Legion.state(p.getServer()).of(p.getUUID());
        check(!Orders.hears(p, Stage.CELESTIAL, c), "a construct beyond the command range does not hear");
        Commanders.second(p, mine);
        check(Commanders.leader(c.id) == commander && Commanders.leader(far.id) == null && Commanders.leader(lead.id) == null,
                "a Commander leads those near it, not those far off, and not itself");
        check(Orders.hears(p, Stage.CELESTIAL, c), "one that a Commander leads hears whatever its Commander hears");
        check(!Orders.hears(p, Stage.CELESTIAL, far), "the one out of its reach still does not");
        double pace = body.getAttributeValue(Attributes.MOVEMENT_SPEED), base = body.getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
        check(near(pace, base * (1 + k.speedPercent / 100.0)), "and keeps step a tenth faster: " + pace + " against " + base);
        var cow = ctx.spawnWithNoFreeWill(EntityType.COW, 2, 2, 5);
        commander.setTarget(cow);
        check(!Bonus.network(p) && Targeting.pick(body, null, null) == cow, "with no Armorer, one that is led still takes up what its Commander fights");
        check(Targeting.pick(other, null, null) == null, "which one that is not led does not");
        commander.setTarget(null);
        int leads = k.leads;
        try {
            k.leads = 0;
            Commanders.second(p, mine);
            check(Commanders.leader(c.id) == null && near(body.getAttributeValue(Attributes.MOVEMENT_SPEED), base), "a Commander leads only so many, and the rest keep their own pace");
        } finally {
            k.leads = leads;
        }
        check(Legion.most(p, Stage.CELESTIAL) == Stage.CELESTIAL.numbers().constructs, "a Commander adds no constructs to its owner's count");
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void hephaestus(GameTestHelper ctx) {
        Config.Ultimate n = Config.get().ultimate;
        ServerPlayer p = owner(ctx, "Smith", 81, Stage.SOVEREIGN, 400000, 900000);
        forgetAll(p);
        check("not_awakened".equals(Ultimates.cannotAscend(p)) && "not_awakened".equals(Ultimates.choose(p, Ultimates.HEPHAESTUS)), "a Sovereign Armor that has not awakened has no choice to make");
        become(p, Stage.ABYSSAL);
        energy(p, 400000, 900000);
        check("no_armorer".equals(Ultimates.cannotAscend(p)), "nor one without Armorer");
        teach(p, ArmorSkills.ARMORER.get(), false);
        check("not_mastered".equals(Ultimates.cannotAscend(p)), "nor one that has not mastered it");
        teach(p, ArmorSkills.ARMORER.get(), true);
        check(Ultimates.cannotAscend(p) == null, "awakened, with Armorer mastered, it may choose");
        double capacity = Legion.capacity(p, Stage.ABYSSAL);
        Stats heavy = stats(p, NETHERITE, Items.NETHERITE_SWORD, Stage.ABYSSAL), light = stats(p, LEATHER, null, Stage.ABYSSAL);
        check(heavy.capacity() >= n.armamentFromCapacity && light.capacity() < n.armamentFromCapacity, "a netherite set is a heavy construct, a leather one is not");
        check(Bonus.forge(p) == 1 && Bonus.upkeep(p, heavy) == 1 && Bonus.arsenal(p) == 0 && Bonus.wake(p) == 1, "before the choice, nothing of it is at work");
        check("nothing".equals(Ultimates.choose(p, "zeus")), "there are only two to choose from");
        check(Ultimates.choose(p, Ultimates.HEPHAESTUS) == null && Ultimates.has(p, Ultimates.HEPHAESTUS), "it chooses Hephaestus");
        check("chosen".equals(Ultimates.choose(p, Ultimates.AEGIS)) && !Ultimates.has(p, Ultimates.AEGIS) && Ultimates.HEPHAESTUS.equals(Ultimates.chosen(p)), "and the choice is final");
        check(SkillAPI.getSkillsFrom(p).getSkill(ArmorSkills.ARMORER.get()).isPresent(), "Armorer is kept");

        check(near(Legion.capacity(p, Stage.ABYSSAL) - capacity, Stage.ABYSSAL.numbers().capacity * n.authorityCapacityPercent / 100.0), "Legion Authority: a fifth more command");
        check(near(Bonus.forge(p), n.foundryTimes), "Spiritual Foundry: work on armor costs less");
        check(near(Bonus.upkeep(p, heavy), n.armamentUpkeepTimes) && Bonus.upkeep(p, light) == 1, "Divine Armament: strong constructs are kept for less, slight ones as before");
        check(Bonus.arsenal(p) == n.arsenalVessels && near(Bonus.wake(p), n.arsenalWakeTimes), "Sovereign Arsenal: more sleepers, woken fast");

        double had = T.magicule(p);
        Stats iron = stats(p, IRON, Items.IRON_SWORD, Stage.ABYSSAL);
        Construct c = raise(p, IRON, Items.IRON_SWORD, Construct.Role.NONE);
        double paid = had - T.magicule(p);
        check(near(paid, Economy.create(T.maxMagicule(p), Stage.ABYSSAL.numbers().capacity, iron) * n.foundryTimes), "raising costs seven tenths: " + paid);
        check(Dormancy.rest(p, c) == Dormancy.Answer.OK, "put to sleep");
        had = T.magicule(p);
        check(Dormancy.wake(p, c) == Dormancy.Answer.OK, "woken");
        check(near(had - T.magicule(p), Math.max(1, c.invested * Config.get().legion.wakeCostShare * n.arsenalWakeTimes)), "waking costs a fifth: " + (had - T.magicule(p)));
        check(c.wakeAt - p.level().getGameTime() <= (long) (Config.get().legion.wakeSeconds * 20 * n.arsenalWakeTimes) + 1, "and takes a fifth of the time");
        c.wakeAt = 0;
        c.life = Construct.Life.ACTIVE;
        Legion.second(p);
        ConstructEntity body = Legion.body(c.id);
        check(body != null, "it has a body again");

        // Shared Perception
        Zombie zombie = ctx.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
        body.setPos(zombie.getX() + 2, zombie.getY(), zombie.getZ());
        had = T.magicule(p);
        check(Ultimates.perceive(p), "Shared Perception tells of the legion");
        check(zombie.hasEffect(MobEffects.GLOWING), "and outlines the monster near a construct");
        check(near(had - T.magicule(p), T.share(p, n.perceptionCostPercent)), "for magicules");
        zombie.removeAllEffects();
        T.existence(p).setMagicule(5);
        check(!Ultimates.perceive(p) && !zombie.hasEffect(MobEffects.GLOWING), "without them, nothing is shown");
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void aegis(GameTestHelper ctx) {
        Config.Ultimate n = Config.get().ultimate;
        Ultimates.forget();
        ServerPlayer p = owner(ctx, "Bulwark", 82, Stage.CELESTIAL, 400000, 900000);
        forgetAll(p);
        teach(p, ArmorSkills.ARMORER.get(), true);
        var magic = ctx.getLevel().damageSources().magic();
        double share = Stage.CELESTIAL.numbers().interceptPercent;
        check(Ultimates.choose(p, Ultimates.AEGIS) == null && Ultimates.has(p, Ultimates.AEGIS), "it chooses Aegis");
        check(Bonus.forge(p) == 1 && Bonus.arsenal(p) == 0, "and has nothing of Hephaestus");

        // Absolute Guard, on itself when nobody wears it
        double had = T.magicule(p);
        check(Ultimates.guard(p) && Ultimates.guarded(p), "Absolute Guard is raised");
        check(near(had - T.magicule(p), T.share(p, n.guardCostPercent)), "for a good part of its magicules");
        had = T.magicule(p);
        Changeable<Float> blow = Changeable.of(10f);
        Ultimates.hurt(p, magic, blow);
        check(near(blow.get(), 10 * (1 - n.guardStopsPercent / 100.0)), "it stops four fifths of a blow: " + blow.get());
        check(near(had - T.magicule(p), 10 * n.guardStopsPercent / 100.0 * T.share(p, n.guardCostPercentPerDamage)), "and every point stopped is paid for");
        T.existence(p).setMagicule(1 + 2 * T.share(p, n.guardCostPercentPerDamage));
        blow = Changeable.of(10f);
        Ultimates.hurt(p, magic, blow);
        check(near(blow.get(), 8f) && !Ultimates.guarded(p), "an armor that cannot pay stops only what it can pay for, and the guard falls: " + blow.get());
        blow = Changeable.of(10f);
        Ultimates.hurt(p, magic, blow);
        check(blow.get() == 10f, "after which blows land whole");
        T.existence(p).setMagicule(900000);

        // Spiritual Sanctuary
        Construct c = raise(p, IRON, null, Construct.Role.NONE);
        ConstructEntity body = Legion.body(c.id);
        Zombie zombie = ctx.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
        body.setPos(p.getX() + 2, p.getY(), p.getZ());
        check(!Ultimates.sheltered(body), "no sanctuary yet");
        had = T.magicule(p);
        check(Ultimates.sanctuary(p), "Spiritual Sanctuary is raised");
        check(near(had - T.magicule(p), T.share(p, n.sanctuaryCostPercent)), "for magicules");
        check(Ultimates.sheltered(p) && Ultimates.sheltered(body) && !Ultimates.sheltered(zombie), "it shelters its owner and its owner's constructs, not a monster");
        blow = Changeable.of(10f);
        Ultimates.hurt(body, magic, blow);
        check(near(blow.get(), 10 * (1 - n.sanctuaryEasesPercent / 100.0)), "blows on those sheltered land lighter: " + blow.get());
        blow = Changeable.of(10f);
        Ultimates.hurt(zombie, magic, blow);
        check(blow.get() == 10f, "and on a monster as ever");
        body.setHealth(body.getMaxHealth() - 5);
        zombie.setHealth(5);
        had = T.magicule(p);
        Ultimates.second(ctx.getLevel().getServer());
        check(near(body.getHealth(), body.getMaxHealth() - 5 + n.sanctuaryHealPerSecond) && zombie.getHealth() == 5, "the sheltered mend, a monster does not");
        check(near(had - T.magicule(p), T.share(p, n.sanctuaryCostPercentPerSecond)), "and every second of it is paid for");
        body.setPos(p.getX() + n.sanctuaryRadius + 3, p.getY(), p.getZ());
        check(!Ultimates.sheltered(body), "outside it there is no shelter");
        T.existence(p).setMagicule(2);
        Ultimates.second(ctx.getLevel().getServer());
        check(!Ultimates.sheltered(p), "it falls when it cannot be paid for");
        T.existence(p).setMagicule(900000);
        zombie.discard();

        // Life Link, Energy Circulation, Guardian Intervention: worn by a player
        ServerPlayer host = player(ctx, "Host", 83, 3, 3);
        ctx.getLevel().addFreshEntity(host);
        energy(host, 1000, 1000);
        T.existence(host).setMagicule(100);
        put(p, EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        String why = Links.attach(p, host);
        check(why == null, "worn by a player: " + why);
        Link link = Links.of(host);
        check(near(Links.share(link, 0), (share + n.lifeLinkInterceptPoints) / 100.0), "Life Link: it takes ten points more of each blow: " + Links.share(link, 0));
        check(near(Bonus.interceptCost(p), n.lifeLinkCostTimes), "for less");
        had = T.magicule(p);
        double hosts = T.magicule(host);
        check(Links.act(p, Links.TRANSFER) == null, "it gives of its magicules");
        check(had - T.magicule(p) > 0 && near(T.magicule(host) - hosts, Math.min(1000 - hosts, (had - T.magicule(p)) * n.circulationTimes)),
                "Energy Circulation: they arrive half as much again: " + (T.magicule(host) - hosts) + " for " + (had - T.magicule(p)));
        zavi.livingarmor.race.Deeds.set(p, "intervenedAt", -1000000);
        T.memory(p).remove("intervenedAt");
        host.setHealth(4);
        p.setHealth(p.getMaxHealth());
        had = T.magicule(p);
        float health = p.getHealth();
        blow = Changeable.of(30f);
        Links.hurt(host, magic, blow);
        check(blow.get() == 0f, "Guardian Intervention: a blow that would kill the wearer is taken whole: " + blow.get());
        check(p.getHealth() < health && had - T.magicule(p) >= T.share(p, n.interventionCostPercent) - 1, "at great cost to the armor: health " + p.getHealth() + ", magicules " + (had - T.magicule(p)));
        p.setHealth(p.getMaxHealth());
        blow = Changeable.of(30f);
        Links.hurt(host, magic, blow);
        check(blow.get() > 0f, "and not again for a long while");
        host.setHealth(20);
        blow = Changeable.of(3f);
        T.memory(p).remove("intervenedAt");
        Links.hurt(host, magic, blow);
        check(blow.get() > 0f && !T.memory(p).contains("intervenedAt"), "a blow that would not kill is shared as ever");
        Links.end(link, Links.End.LEFT);

        // the Multi-Guardian Network: a construct worn by somebody
        c.reserve = Stats.of(c, Stage.CELESTIAL).reserve();
        body.setPos(host.getX() + 1, host.getY(), host.getZ());
        why = Links.attach(ctx.getLevel().getServer(), c, host);
        check(why == null, "a construct is worn: " + why);
        check(near(Links.share(Links.of(host), 0), (Config.get().worn.constructInterceptPercent + n.guardiansInterceptPoints) / 100.0), "worn constructs take fifteen points more of each blow");
        Links.end(Links.of(host), Links.End.ORDERED);
        host.discard();
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void domain(GameTestHelper ctx) {
        Config.Domain n = Config.get().domain;
        Domain.forget();
        ServerPlayer p = owner(ctx, "Monarch", 84, Stage.LORD, 400000, 900000);
        forgetAll(p);
        var server = ctx.getLevel().getServer();
        ManasSkill skill = ArmorSkills.BY_KEY.get(ArmorSkills.DOMAIN).get();
        check(!((ArmorRace) Races.of(Stage.LORD)).getIntrinsicSkills(raceOf(p), p).contains(skill)
                && ((ArmorRace) Races.of(Stage.SOVEREIGN)).getIntrinsicSkills(raceOf(p), p).contains(skill), "Sovereign's Domain comes with the Sovereign Armor, not before");
        check("not_sovereign".equals(Domain.raise(p)), "an Arcane Armor Lord cannot raise one");
        become(p, Stage.SOVEREIGN);
        energy(p, 400000, 900000);
        Construct plain = raise(p, IRON, Items.IRON_SWORD, Construct.Role.NONE);
        Construct guard = raise(p, IRON, Items.IRON_SWORD, Construct.Role.GUARDIAN);
        ConstructEntity body = Legion.body(plain.id), guardian = Legion.body(guard.id);
        body.setPos(p.getX() + 2, p.getY(), p.getZ());
        guardian.setPos(p.getX() - 2, p.getY(), p.getZ());
        Zombie zombie = ctx.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
        check(!Bonus.network(p) && Bonus.ward(p, guardian) == 1, "before it, no shared foes and no firmer defenders");
        T.existence(p).setMagicule(100);
        check("no_magicules".equals(Domain.raise(p)) && Domain.of(p.getUUID()) == null, "it cannot be raised without magicules");
        T.existence(p).setMagicule(900000);
        check(Domain.raise(p) == null && Domain.of(p.getUUID()) != null, "the domain is raised");
        check(near(900000 - T.magicule(p), T.share(p, n.costPercent)), "for a tenth of its magicules");
        check("standing".equals(Domain.raise(p)), "one at a time");
        check(Domain.covers(p.getUUID(), body) && Domain.covers(p.getUUID(), zombie), "it covers the ground about its owner");
        check(Bonus.network(p), "inside, constructs share their foes");
        check(near(Bonus.ward(p, guardian), 1 - n.defendersEasePercent / 100.0) && Bonus.ward(p, body) == 1, "Guardians stand firmer, others as before");
        plain.reserve = 0;
        double had = T.magicule(p), base = body.getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
        Domain.second(server);
        check(near(had - T.magicule(p), T.share(p, n.costPercentPerSecond)), "every second of it is paid for");
        check(near(body.getAttributeValue(Attributes.MOVEMENT_SPEED), base * (1 + n.speedPercent / 100.0)), "constructs inside move a fifth faster");
        check(near(plain.reserve, Stats.of(plain, Stage.SOVEREIGN).reserve() * n.reservePercentPerSecond / 100.0), "and are refilled from it: " + plain.reserve);
        check(zombie.hasEffect(MobEffects.GLOWING) && !zombie.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "the owner is shown the foes inside; a plain Sovereign's domain does not slow them");
        check(!guardian.hasEffect(MobEffects.GLOWING), "its own are not marked");
        float blow = loss(zombie, ctx.getLevel().damageSources().mobAttack(body), 6f);
        Domain.forget();
        check(near(loss(zombie, ctx.getLevel().damageSources().mobAttack(body), 6f), blow), "it adds nothing to anybody's blows");

        // how it ends
        check(Domain.raise(p) == null, "raised again");
        body.setPos(p.getX() + n.radius + 4, p.getY(), p.getZ());
        Domain.second(server);
        check(near(body.getAttributeValue(Attributes.MOVEMENT_SPEED), base), "a construct outside it gets nothing from it");
        body.setPos(p.getX() + 2, p.getY(), p.getZ());
        Domain.second(server);
        double x = p.getX();
        p.setPos(x + n.radius + 4, p.getY(), p.getZ());
        Domain.second(server);
        check(Domain.of(p.getUUID()) == null && !Bonus.network(p), "it falls when its owner steps out of it");
        check(near(body.getAttributeValue(Attributes.MOVEMENT_SPEED), base), "and its gifts go with it");
        p.setPos(x, p.getY(), p.getZ());
        check(Domain.raise(p) == null, "raised again");
        var soul = T.existence(p);
        double most = p.getAttributeValue(io.github.manasmods.tensura.registry.attribute.TensuraAttributes.MAX_SPIRITUAL_HEALTH);
        soul.setSpiritualHealth(soul.getSpiritualHealth() - most * (n.breaksOnSoulLossPercent + 1) / 100.0);
        Domain.second(server);
        check(Domain.of(p.getUUID()) == null, "a hard blow to the owner's soul breaks it: soul " + soul.getSpiritualHealth() + " of " + most);
        soul.setSpiritualHealth(most);
        check(Domain.raise(p) == null, "raised again");
        T.existence(p).setMagicule(2);
        Domain.second(server);
        check(Domain.of(p.getUUID()) == null, "and so does running dry");
        T.existence(p).setMagicule(900000);

        // each path's own
        become(p, Stage.ABYSSAL);
        energy(p, 400000, 900000);
        zombie.removeAllEffects();
        check(Domain.raise(p) == null, "an Abyssal domain");
        Domain.second(server);
        check(zombie.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "slows the foes inside");
        Domain.forget();
        become(p, Stage.CELESTIAL);
        energy(p, 400000, 900000);
        body = Legion.body(plain.id);
        check(Domain.raise(p) == null, "a Celestial domain");
        body.setPos(p.getX() + 2, p.getY(), p.getZ());
        body.setHealth(body.getMaxHealth() - 4);
        zombie.removeAllEffects();
        Domain.second(server);
        check(near(body.getHealth(), body.getMaxHealth() - 4 + n.celestialHealPerSecond) && !zombie.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "mends its own side instead: " + body.getHealth());
        Domain.forget();
        zombie.discard();
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void soundsAndPictures(GameTestHelper ctx) throws java.io.IOException {
        String listing;
        try (var in = UltimateTests.class.getResourceAsStream("/assets/psycho_living_armor/sounds.json")) {
            check(in != null, "sounds.json is in the mod");
            listing = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        for (String name : zavi.livingarmor.Sounds.NAMES) {
            check(UltimateTests.class.getResource("/assets/psycho_living_armor/sounds/" + name + ".ogg") != null, "the recording of " + name + " is in the mod");
            check(listing.contains("\"" + name + "\""), name + " is named in sounds.json");
            check(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.containsKey(zavi.livingarmor.LivingArmor.id(name)), name + " is a sound the game knows");
        }
        for (String key : List.of(ArmorSkills.VESSEL, ArmorSkills.POSSESSION, ArmorSkills.ANIMATION, ArmorSkills.COMMAND, ArmorSkills.RECALL, ArmorSkills.DOMAIN, "armorer",
                Ultimates.HEPHAESTUS, Ultimates.AEGIS)) {
            check(UltimateTests.class.getResource("/assets/psycho_living_armor/textures/skill/" + key + ".png") != null, "the picture of " + key + " is in the mod");
        }
        check(UltimateTests.class.getResource("/assets/psycho_living_armor/icon.png") != null, "the mod has its icon");
        ctx.succeed();
    }

    /** A whole legion at once: 24 constructs with enemies about, and what the mod's own work each tick costs. */
    @GameTest(template = EMPTY_STRUCTURE, batch = "legion24", timeoutTicks = 400)
    public void twentyFour(GameTestHelper ctx) {
        ServerPlayer p = OrderTests.owner(ctx, "Twentyfour", 77, Stage.SOVEREIGN, 400000, 900000);
        net.minecraft.server.MinecraftServer server = p.getServer();
        for (int i = 0; i < 24; i++) {
            OrderTests.raise(p, Kit.IRON, i % 2 == 0 ? Items.IRON_SWORD : null);
        }
        check(Legion.serving(server, p.getUUID()) == 24, "a Sovereign Armor keeps 24 constructs: " + Legion.serving(server, p.getUUID()));
        for (int i = 0; i < 6; i++) {
            Zombie z = EntityType.ZOMBIE.create(ctx.getLevel());
            z.setPos(p.getX() + 3 + i, p.getY(), p.getZ() + 3);
            ctx.getLevel().addFreshEntity(z);
        }
        ctx.runAfterDelay(40, () -> {
            zavi.livingarmor.Hook.spent = 0;
            zavi.livingarmor.Hook.ticks = 0;
        });
        ctx.runAfterDelay(240, () -> {
            int bodies = 0;
            for (var c : Legion.state(server).of(p.getUUID())) {
                if (Legion.body(c.id) != null) {
                    bodies++;
                }
            }
            double each = zavi.livingarmor.Hook.spent / 1.0e6 / Math.max(1, zavi.livingarmor.Hook.ticks);
            zavi.livingarmor.LivingArmor.LOG.info("[perf] 24 constructs ({} in the world): the mod's own work is {} ms a tick; the server's average tick is {} ms",
                    bodies, String.format("%.3f", each), String.format("%.2f", server.getAverageTickTimeNanos() / 1.0e6));
            check(bodies >= 20, "the legion stands in the world: " + bodies);
            check(each < 5.0, "the mod's own work for 24 constructs stays well inside a tick: " + each + " ms");
            ctx.succeed();
        });
    }
}
