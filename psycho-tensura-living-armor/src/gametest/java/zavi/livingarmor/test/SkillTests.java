package zavi.livingarmor.test;

import io.github.manasmods.manascore.skill.api.ManasSkill;
import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.tensura.ability.SkillHelper;
import io.github.manasmods.tensura.registry.skill.ExtraSkills;
import io.github.manasmods.tensura.registry.skill.UniqueSkills;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.legion.Stats;
import zavi.livingarmor.legion.Targeting;
import zavi.livingarmor.link.Link;
import zavi.livingarmor.link.Links;
import zavi.livingarmor.race.ArmorRace;
import zavi.livingarmor.race.Deeds;
import zavi.livingarmor.race.Races;
import zavi.livingarmor.skill.ArmorSkills;
import zavi.livingarmor.skill.ArmorerSkill;
import zavi.livingarmor.vessel.Vessel;

import java.util.List;

import static zavi.livingarmor.test.Kit.*;
import static zavi.livingarmor.test.OrderTests.owner;

/** The race's own skills and the Unique Skill Armorer, beside the real Tensura. */
public class SkillTests implements FabricGameTest {
    private static ManasSkillInstance teach(ServerPlayer p, ManasSkill skill) {
        var skills = SkillAPI.getSkillsFrom(p);
        if (skills.getSkill(skill).isEmpty()) {
            SkillHelper.learnSkill(p, skill);
        }
        ManasSkillInstance instance = skills.getSkill(skill).orElseThrow();
        instance.setMastery(Math.max(0, instance.getMastery()));
        return instance;
    }

    private static void forget(ServerPlayer p, ManasSkill skill) {
        if (SkillAPI.getSkillsFrom(p).getSkill(skill).isPresent()) {
            SkillAPI.getSkillsFrom(p).forgetSkill(skill);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void raceSkills(GameTestHelper ctx) {
        ServerPlayer p = owner(ctx, "Adept", 60, Stage.ENCHANTED, 6000, 14000);
        List<ManasSkill> born = ((ArmorRace) Races.of(Stage.LIVING)).getIntrinsicSkills(raceOf(p), p);
        for (String key : List.of(ArmorSkills.VESSEL, ArmorSkills.POSSESSION, ArmorSkills.ANIMATION, ArmorSkills.COMMAND)) {
            check(born.contains(ArmorSkills.BY_KEY.get(key).get()), "a Living Armor is born with " + key);
        }
        check(!born.contains(ArmorSkills.BY_KEY.get(ArmorSkills.RECALL).get()), "but not yet with Emergency Recall");
        check(((ArmorRace) Races.of(Stage.DREAD)).getIntrinsicSkills(raceOf(p), p).contains(ArmorSkills.BY_KEY.get(ArmorSkills.RECALL).get()), "which a Dread Armor has");
        ManasSkill recallSkill = ArmorSkills.BY_KEY.get(ArmorSkills.RECALL).get();
        check(recallSkill.getName() != null && recallSkill.getRegistryName().toString().equals("psycho_living_armor:emergency_recall"), "and Tensura knows them by name");

        // Emergency Recall, pressed as a skill
        become(p, Stage.DREAD);
        energy(p, 40000, 100000);
        Construct c = OrderTests.raise(p, IRON, null);
        ConstructEntity body = Legion.body(c.id);
        body.teleportTo(p.getX() + 5, p.getY(), p.getZ() + 2);
        double had = T.magicule(p);
        ManasSkillInstance recall = teach(p, recallSkill);
        recallSkill.onPressed(recall, p, 0, 0);
        check(Legion.body(c.id).distanceTo(p) < 3.5 && T.magicule(p) < had, "Emergency Recall brings a construct to its owner's side, for magicules: " + Legion.body(c.id).distanceTo(p));

        // Symbiotic Possession, pressed while looking at a player
        ServerPlayer friend = player(ctx, "Friend", 61, 4, 6);
        ctx.getLevel().addFreshEntity(friend);
        wear(p, IRON);
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, friend.getEyePosition());
        check(ArmorSkills.lookedAt(p, 6, e -> e instanceof ServerPlayer) == friend, "it knows whom it is looking at");
        ManasSkill possession = ArmorSkills.BY_KEY.get(ArmorSkills.POSSESSION).get();
        possession.onPressed(teach(p, possession), p, 0, 0);
        check(Links.answer(friend, true), "pressed, Symbiotic Possession asks the player looked at, who may say yes");
        check(Links.ofArmor(p.getUUID()) != null && Links.of(friend) != null && p.isSpectator(), "and is then worn");

        // from inside a wearer: its own skills, and Tensura's by kind
        ManasSkill sense = ExtraSkills.MAGIC_SENSE.get(), unique = UniqueSkills.BERSERKER.get();
        ManasSkillInstance senseHas = teach(p, sense), uniqueHas = teach(p, unique);
        check(possession.canInteractSkill(SkillAPI.getSkillsFrom(p).getSkill(possession).orElseThrow(), p), "a worn armor can use its own skills");
        check(sense.canInteractSkill(senseHas, p) && sense.canActivateSkill(senseHas, p, 0), "and Tensura's extra skills, which Tensura itself refuses a spectator");
        check(!unique.canInteractSkill(uniqueHas, p), "but no Unique Skill of Tensura's, unless the host says so");
        Config.get().worn.skillsWhileWorn.add(unique.getRegistryName().toString());
        Config.get().worn.skillsNeverWhileWorn.add(sense.getRegistryName().toString());
        try {
            check(unique.canInteractSkill(uniqueHas, p) && !sense.canInteractSkill(senseHas, p), "the host's two lists decide otherwise");
        } finally {
            Config.get().worn.skillsWhileWorn.clear();
            Config.get().worn.skillsNeverWhileWorn.clear();
        }
        possession.onPressed(SkillAPI.getSkillsFrom(p).getSkill(possession).orElseThrow(), p, 0, 0);
        check(Links.ofArmor(p.getUUID()) == null && !p.isSpectator(), "pressed again, it leaves its wearer");
        p.setGameMode(GameType.SPECTATOR);
        check(!sense.canInteractSkill(senseHas, p), "an armor that is merely a spectator, and not worn, is refused as anyone is");
        p.setGameMode(GameType.SURVIVAL);
        forget(p, sense);
        forget(p, unique);
        friend.discard();
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void armorer(GameTestHelper ctx) {
        Config.Armorer n = Config.get().armorer;
        ServerPlayer p = owner(ctx, "Artificer", 62, Stage.LIVING, 600, 1200);
        ManasSkill skill = ArmorSkills.ARMORER.get();
        forget(p, skill);
        Deeds.set(p, Deeds.FORGED, n.needForged);
        Deeds.set(p, Deeds.COMMANDED, n.needCommanded);
        check(!ArmorSkills.check(p), "a first-stage spirit does not learn Armorer, whatever it has done");
        become(p, Stage.DREAD);
        energy(p, 40000, 100000);
        check(!ArmorSkills.check(p), "nor one that has not worked on armor");
        Deeds.set(p, Deeds.FORGED, n.needForged);
        Deeds.set(p, Deeds.COMMANDED, n.needCommanded - 1);
        check(!ArmorSkills.check(p), "nor one that has not commanded enough");

        int most = Legion.most(p, Stage.DREAD);
        double capacity = Legion.capacity(p, Stage.DREAD);
        wear(p, IRON);
        Vessel.apply(p, Stage.DREAD, false);
        Deeds.set(p, Deeds.COMMANDED, n.needCommanded);
        check(ArmorSkills.check(p) && SkillAPI.getSkillsFrom(p).getSkill(skill).isPresent(), "work on armor and command of it teach Armorer");
        check(!ArmorSkills.check(p), "once");
        ManasSkillInstance has = SkillAPI.getSkillsFrom(p).getSkill(skill).orElseThrow();
        has.setMastery(Math.max(0, has.getMastery()));
        check(ArmorSkills.armorerStrength(p) == 1, "and it is at work");

        // Parallel Command and Armor Manipulation
        check(Legion.most(p, Stage.DREAD) == most + 1 && near(Legion.capacity(p, Stage.DREAD), capacity * 1.1), "Parallel Command: one more construct and a tenth more command");
        Construct c = OrderTests.raise(p, IRON, null);
        ConstructEntity body = Legion.body(c.id);
        double range = Stage.DREAD.numbers().commandRange;
        body.teleportTo(p.getX() + range * 1.2, p.getY(), p.getZ());
        check(Orders.hears(p, Stage.DREAD, c), "Armor Manipulation: it is heard a quarter further off");
        body.teleportTo(p.getX() + range * 1.3, p.getY(), p.getZ());
        check(!Orders.hears(p, Stage.DREAD, c), "and no further");
        body.teleportTo(p.getX() + 2, p.getY(), p.getZ());

        // Shared Armament
        Zombie wearer = ctx.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
        ItemStack chest = new ItemStack(Items.IRON_CHESTPLATE);
        chest.enchant(ctx.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION), 4);
        put(p, EquipmentSlot.CHEST, chest);
        check(Links.attach(p, wearer) == null, "worn");
        Link link = Links.of(wearer);
        double with = Links.protection(link);
        has.setMastery(-50);
        double without = Links.protection(link);
        has.setMastery(0);
        check(near(with - without, 4 * Config.get().worn.protectPercentPerEnchantLevel / 100.0 * (n.armamentTimes - 1)), "Shared Armament: a wearer gets half as much again from its enchantments: " + with + " against " + without);
        Links.end(link, Links.End.LEFT);
        wearer.discard();

        // Tactical Network
        Construct other = OrderTests.raise(p, LEATHER, null);
        ConstructEntity fellow = Legion.body(other.id);
        Cow cow = ctx.spawnWithNoFreeWill(EntityType.COW, 6, 2, 6);
        check(Targeting.pick(body, null, null) == null, "a cow is nothing a construct takes up by itself");
        fellow.setTarget(cow);
        check(Targeting.pick(body, null, null) == cow, "Tactical Network: but it takes up what a fellow is fighting: fellow's target " + fellow.getTarget() + ", network "
                + zavi.livingarmor.legion.Bonus.network(body.getOwner()) + ", may " + Targeting.may(body, cow, false) + ", same owner " + body.sameOwner(fellow) + ", apart " + fellow.distanceTo(body));
        has.setMastery(-50);
        check(Targeting.pick(body, null, null) == null, "which it would not without Armorer");
        has.setMastery(0);
        fellow.setTarget(null);
        cow.discard();

        // Spiritual Imbuement
        Stats s = Stats.of(c, Stage.DREAD);
        c.reserve = s.reserve() - 100;
        double had = T.magicule(p);
        check(ArmorerSkill.imbue(p, Stage.DREAD, body, false), "imbued");
        check(near(c.reserve, s.reserve()) && near(had - T.magicule(p), 100 + T.maxMagicule(p) * n.imbuePercent / 100.0), "Imbuement fills its reserve, for that and a share of one's own: " + (had - T.magicule(p)));
        fellow.teleportTo(body.getX() + 30, body.getY(), body.getZ());   // no Guardian here, but keep the sums clean
        body.invulnerableTime = 0;
        float health = body.getHealth();
        body.hurt(ctx.getLevel().damageSources().magic(), 10f);
        float steadied = health - body.getHealth();
        c.imbuedUntil = 0;
        body.invulnerableTime = 0;
        body.setHealth(health);
        body.hurt(ctx.getLevel().damageSources().magic(), 10f);
        check(near(steadied, (health - body.getHealth()) * n.imbueDamageTimes), "and blows land a fifth lighter on it for a while: " + steadied + " against " + (health - body.getHealth()));
        T.existence(p).setMagicule(5);
        check(!ArmorerSkill.imbue(p, Stage.DREAD, body, false), "it cannot be done without magicules");
        T.existence(p).setMagicule(50000);

        // Spiritual Repair
        p.getInventory().clearContent();
        ItemStack worn = body.getItemBySlot(EquipmentSlot.CHEST);
        worn.setDamageValue(200);
        body.setHealth(body.getMaxHealth());
        check(ArmorerSkill.repair(p, Stage.DREAD, body) == 0 && worn.getDamageValue() == 200, "Spiritual Repair makes nothing from nothing: no iron, no repair");
        p.getInventory().add(new ItemStack(Items.IRON_INGOT, 2));
        double forged = Deeds.of(p, Deeds.FORGED);
        check(ArmorerSkill.repair(p, Stage.DREAD, body) == 1, "with iron, it repairs in the field");
        int half = (int) Math.ceil(worn.getMaxDamage() * Config.get().forge.repairPercentPerMaterial / 100.0 * n.repairGoesFurther);
        check(worn.getDamageValue() == 200 - half && p.getInventory().countItem(Items.IRON_INGOT) == 1, "an ingot goes twice as far as in the workshop: " + worn.getDamageValue());
        check(Deeds.of(p, Deeds.FORGED) == forged + 1, "and it counts as work on armor");
        for (EquipmentSlot slot : zavi.livingarmor.Gear.ARMOR) {
            p.setItemSlot(slot, ItemStack.EMPTY);
        }
        put(p, EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        ItemStack own = p.getItemBySlot(EquipmentSlot.LEGS);
        own.setDamageValue(100);
        int did = ArmorerSkill.repair(p, Stage.DREAD, null);
        check(did == 1 && own.getDamageValue() < 100 && p.getInventory().countItem(Items.IRON_INGOT) == 0, "with nothing looked at, it repairs one's own vessel: " + did + ", wear " + own.getDamageValue() + ", ingots " + p.getInventory().countItem(Items.IRON_INGOT));

        // Analyze Equipment
        String told = ArmorerSkill.report(p, Stage.DREAD, body).stream().map(line -> line.getString()).reduce("", (a, b) -> a + "\n" + b);
        check(told.contains("Iron Chestplate") && told.contains("Construct:"), "Analyze Equipment tells what a construct wears and is: " + told);
        Zombie bare = ctx.spawnWithNoFreeWill(EntityType.ZOMBIE, 5, 2, 2);
        bare.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
        told = ArmorerSkill.report(p, Stage.DREAD, bare).stream().map(line -> line.getString()).reduce("", (a, b) -> a + "\n" + b);
        check(told.contains("Golden Helmet") && told.contains("1 of 4"), "and that one helmet is no set: " + told);
        for (EquipmentSlot slot : zavi.livingarmor.Gear.ARMOR) {
            bare.setItemSlot(slot, new ItemStack(DIAMOND[3 - slot.getIndex()]));
        }
        told = ArmorerSkill.report(p, Stage.DREAD, bare).stream().map(line -> line.getString()).reduce("", (a, b) -> a + "\n" + b);
        check(told.contains("As a construct"), "and what a full set would be as a construct: " + told);
        bare.discard();

        // mastered, its gifts are greater
        has.setMastery(skill.getMaxMastery());
        check(has.isMastered(p) && near(Legion.capacity(p, Stage.DREAD), capacity * (1 + 0.1 * n.masteredTimes)), "mastered, Parallel Command gives half as much again");
        forget(p, skill);
        check(Legion.most(p, Stage.DREAD) == most && near(Legion.capacity(p, Stage.DREAD), capacity), "and without the skill there is none of it");
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void riteOfSteel(GameTestHelper ctx) {
        ServerPlayer p = armor(ctx, "Rite", 71, 2, 2, Stage.LIVING);
        var protection = ctx.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION);
        ItemStack piece = new ItemStack(Items.IRON_HELMET);
        piece.enchant(protection, 2);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, piece.copy());
        check("too_young".equals(zavi.livingarmor.race.Ritual.offer(p)) && !p.getMainHandItem().isEmpty(), "the rite is not for a first-stage armor, and takes nothing from it");
        become(p, Stage.ENCHANTED);
        check("no_piece".equals(zavi.livingarmor.race.Ritual.offer(p)), "an empty hand gives nothing");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
        check("no_piece".equals(zavi.livingarmor.race.Ritual.offer(p)) && !p.getMainHandItem().isEmpty(), "a sword is no armor piece");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_HELMET));
        check("not_enchanted".equals(zavi.livingarmor.race.Ritual.offer(p)) && !p.getMainHandItem().isEmpty(), "plain armor is refused and kept");
        int wanted = (int) Config.get().evolving.dreadRitualPieces;
        ArmorRace dread = (ArmorRace) Races.of(Stage.DREAD);
        var need = dread.getEvolutionRequirements(raceOf(p), p).keySet().stream().filter(r -> r instanceof Deeds.Need).reduce((a, b) -> b).orElseThrow();
        for (int i = 1; i <= wanted; i++) {
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, piece.copy());
            check(zavi.livingarmor.race.Ritual.offer(p) == null && p.getMainHandItem().isEmpty(), "an enchanted piece is taken, for good");
            check(Deeds.of(p, Deeds.RITUAL) == i && near(need.getProgress(raceOf(p), p), (float) i / wanted), "and counted towards Dread Armor: " + need.getProgress(raceOf(p), p));
        }
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, piece.copy());
        check("done".equals(zavi.livingarmor.race.Ritual.offer(p)) && !p.getMainHandItem().isEmpty(), "once complete, the rite takes no more");
        var lines = zavi.livingarmor.race.Ritual.account(p);
        check(lines.stream().anyMatch(l -> l.key().equals(Deeds.RITUAL) && l.done() == wanted && l.wanted() == wanted), "the account tells of the rite");
        check(lines.stream().anyMatch(l -> l.key().equals("armorer." + Deeds.FORGED)), "and of what Armorer still asks");
        for (var line : lines) {
            String key = "psycho_living_armor.progress." + line.key();
            check(!net.minecraft.network.chat.Component.translatable(key, 1, 2).getString().equals(key), "no words for " + key);
        }
        become(p, Stage.DREAD);
        check("done".equals(zavi.livingarmor.race.Ritual.offer(p)), "a Dread Armor has no rite left to do");
        ctx.succeed();
    }
}
