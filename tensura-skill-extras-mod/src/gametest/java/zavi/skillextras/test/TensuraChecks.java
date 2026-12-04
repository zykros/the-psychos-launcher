package zavi.skillextras.test;

import io.github.manasmods.manascore.race.api.RaceAPI;
import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.manascore.skill.api.Skills;
import io.github.manasmods.tensura.registry.attribute.TensuraAttributes;
import io.github.manasmods.tensura.registry.race.TensuraRaces;
import io.github.manasmods.tensura.storage.TensuraStorages;
import io.github.manasmods.tensura.storage.ep.IExistence;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import zavi.skillextras.AuraVisual;
import zavi.skillextras.Config;
import zavi.skillextras.tensura.EnergyRegenerationSkill;
import zavi.skillextras.tensura.SlimeOnly;
import zavi.skillextras.tensura.TensuraHook;

import java.util.UUID;

/** The tests that need the real Tensura: Reincarnated on the test server. Only touched when it is there. */
final class TensuraChecks {
    private TensuraChecks() {}

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new GameTestAssertException(what);
        }
    }

    private static ServerPlayer player(GameTestHelper ctx, String name, int id) {
        ServerPlayer p = FakePlayer.get(ctx.getLevel(), new com.mojang.authlib.GameProfile(new UUID(0, 0xb000 + id), name));
        Vec3 at = Vec3.atBottomCenterOf(ctx.absolutePos(new BlockPos(4, 2, 4)));
        p.setPos(at.x, at.y, at.z);
        return p;
    }

    /** A slime is given both skills; someone who is not a slime is not, and loses them on ceasing to be one. */
    static void slimesOnly(GameTestHelper ctx) {
        ServerPlayer slime = player(ctx, "Slimey", 1);
        check(RaceAPI.getRaceFrom(slime).setRace(TensuraRaces.SLIME.get(), false), "could not make the test player a slime");
        Skills skills = SkillAPI.getSkillsFrom(slime);
        check(skills.getSkill(TensuraHook.AURA_PRESSURE.get()).isEmpty(), "Tensura itself does not give a slime Aura Pressure");
        SlimeOnly.check(slime);
        check(skills.getSkill(TensuraHook.AURA_PRESSURE.get()).isPresent(), "a slime is given Aura Pressure");
        check(skills.getSkill(TensuraHook.ENERGY_REGENERATION.get()).isPresent(), "a slime is given Energy Regeneration");
        ManasSkillInstance regen = skills.getSkill(TensuraHook.ENERGY_REGENERATION.get()).get();
        check(regen.getMastery() >= 0, "the skills are ready to use, not still being learnt: mastery " + regen.getMastery());
        check(regen.isToggled(), "Energy Regeneration starts switched on");
        SlimeOnly.check(slime);
        check(skills.getLearnedSkills().stream().filter(i -> i.getSkill() == TensuraHook.AURA_PRESSURE.get()).count() == 1, "checking again does not give it twice");

        check(RaceAPI.getRaceFrom(slime).setRace(TensuraRaces.METAL_SLIME.get(), false), "could not evolve the test player");
        SlimeOnly.check(slime);
        check(skills.getSkill(TensuraHook.AURA_PRESSURE.get()).isPresent() && skills.getSkill(TensuraHook.ENERGY_REGENERATION.get()).isPresent(),
                "a Metal Slime is still a slime and has both");

        check(RaceAPI.getRaceFrom(slime).setRace(TensuraRaces.HUMAN.get(), false), "could not make the test player human");
        SlimeOnly.check(slime);
        check(skills.getSkill(TensuraHook.AURA_PRESSURE.get()).isEmpty() && skills.getSkill(TensuraHook.ENERGY_REGENERATION.get()).isEmpty(),
                "a human does not keep a slime's skills");
        TensuraStorages.getExistenceFrom(slime).setAura(0);
        check(EnergyRegenerationSkill.second(slime) == 0 && TensuraStorages.getExistenceFrom(slime).getAura() == 0, "and Energy Regeneration gives them nothing");

        ServerPlayer human = player(ctx, "Humey", 2);
        check(RaceAPI.getRaceFrom(human).setRace(TensuraRaces.HUMAN.get(), false), "could not make the second test player human");
        SlimeOnly.check(human);
        check(SkillAPI.getSkillsFrom(human).getSkill(TensuraHook.AURA_PRESSURE.get()).isEmpty(), "a human is not given Aura Pressure");
        ctx.succeed();
    }

    /** Energy Regeneration gives back a percentage of the maximum each second while on, twice that once mastered, never past the maximum. */
    static void regeneration(GameTestHelper ctx) {
        ServerPlayer slime = player(ctx, "Regen", 3);
        RaceAPI.getRaceFrom(slime).setRace(TensuraRaces.SLIME.get(), false);
        SlimeOnly.check(slime);
        ManasSkillInstance regen = SkillAPI.getSkillsFrom(slime).getSkill(TensuraHook.ENERGY_REGENERATION.get()).get();
        check(regen.canBeToggled(slime) && regen.isToggled(), "it is a switch, and starts on");
        EnergyHelper.setMaxAura(slime, 2000);
        EnergyHelper.setMaxMagicule(slime, 6000);
        IExistence energy = TensuraStorages.getExistenceFrom(slime);
        energy.setAura(100);
        energy.setMagicule(100);
        check(near(EnergyRegenerationSkill.second(slime), 100), "a second gives 5% of 2000 aura");
        check(near(energy.getAura(), 200), "aura went from 100 to 200: " + energy.getAura());
        check(near(energy.getMagicule(), 400), "magicules went up by 5% of 6000: " + energy.getMagicule());

        energy.setAura(1950);
        EnergyRegenerationSkill.second(slime);
        check(energy.getAura() == 2000, "it stops at the maximum: " + energy.getAura());
        energy.setAura(2500);
        EnergyRegenerationSkill.second(slime);
        check(energy.getAura() == 2500, "and leaves alone aura that is already over it: " + energy.getAura());

        regen.setToggled(false);
        regen.onToggleOff(slime);
        energy.setAura(100);
        check(EnergyRegenerationSkill.second(slime) == 0 && energy.getAura() == 100, "switched off, it gives nothing");

        regen.setToggled(true);
        regen.onToggleOn(slime);
        regen.setMastery(regen.getMaxMastery());
        check(regen.isMastered(slime), "mastered");
        check(near(EnergyRegenerationSkill.second(slime), 200) && near(energy.getAura(), 300), "mastered, it gives 10%: " + energy.getAura());

        // It rests while its owner holds an Aura Pressure, so that skill's cost is really paid.
        AuraVisual.show(slime, 3);
        check(EnergyRegenerationSkill.second(slime) == 0 && near(energy.getAura(), 300), "nothing while an Aura Pressure is held");
        AuraVisual.hide(slime.getUUID());
        check(EnergyRegenerationSkill.second(slime) > 0, "and it carries on afterwards");

        // What 1.0.0 left on a player (it doubled Tensura's regeneration multipliers) is taken off.
        double before = slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER);
        slime.getAttribute(TensuraAttributes.AURA_REGENERATION_MULTIPLIER).addOrReplacePermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                EnergyRegenerationSkill.OLD_MODIFIER, 1.0, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        check(slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER) > before, "the old bonus is on");
        EnergyRegenerationSkill.second(slime);
        check(near(slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER), before), "the old bonus is removed");
        ctx.succeed();
    }

    /** Aura Pressure, held: it drinks aura each second, more as it grows, stops a zombie, and ends when the aura runs out. */
    static void auraPressure(GameTestHelper ctx) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                ctx.setBlock(x, 1, z, Blocks.STONE);
            }
        }
        ServerPlayer slime = player(ctx, "Presser", 4);
        RaceAPI.getRaceFrom(slime).setRace(TensuraRaces.SLIME.get(), false);
        SlimeOnly.check(slime);
        Zombie zombie = ctx.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 4));
        zombie.setNoAi(true);
        double zombieSpeed = zombie.getAttributeValue(Attributes.MOVEMENT_SPEED);
        ManasSkillInstance pressure = SkillAPI.getSkillsFrom(slime).getSkill(TensuraHook.AURA_PRESSURE.get()).get();
        IExistence energy = TensuraStorages.getExistenceFrom(slime);
        EnergyHelper.setMaxAura(slime, 10000);
        double max = EnergyHelper.getMaxAura(slime);
        energy.setAura(max);
        Config c = Config.get();

        check(pressure.canActivateSkill(slime, 0), "it can be used");
        pressure.onPressed(slime, 0, 0);
        double spent = 0;
        for (int t = 0; t < 150; t++) {
            if (t % 20 == 0) {
                spent += c.costAfter(t);
            }
            check(pressure.onHeld(slime, t, 0), "held on at tick " + t + " with " + energy.getAura() + " aura");
        }
        check(near(energy.getAura(), max - spent), "the first seconds cost " + spent + " aura: had " + max + ", has " + energy.getAura());
        check(spent > 8 * c.costAfter(0) && spent < 8 * 15, "a plain number that creeps up from 10 a second, whatever the maximum: " + spent);
        check(AuraVisual.showing(slime.getUUID()), "the aura is showing");
        check(near(AuraVisual.radiusOf(slime.getUUID()), c.radiusAfter(148)), "at the size for 7 seconds held: " + AuraVisual.radiusOf(slime.getUUID()));
        check(AuraVisual.radiusOf(slime.getUUID()) < 6, "which is still small: it grows slowly");
        double speed = zombie.getAttributeValue(Attributes.MOVEMENT_SPEED);
        check(speed > zombieSpeed * 0.4 && speed < zombieSpeed * 0.7, "the zombie is at about half speed: " + speed + " of " + zombieSpeed);

        for (int t = 150; t < 310; t++) {
            check(pressure.onHeld(slime, t, 0), "held on at tick " + t);
        }
        check(zombie.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0, "after 15 seconds the zombie cannot move: " + zombie.getAttributeValue(Attributes.MOVEMENT_SPEED));
        check(slime.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0, "the user can");

        // Out of aura: the next second is refused, and no aura is taken that was not there.
        energy.setAura(c.costAfter(320) * 0.5);
        for (int t = 310; t < 320; t++) {
            check(pressure.onHeld(slime, t, 0), "still held at tick " + t);
        }
        double left = energy.getAura();
        check(!pressure.onHeld(slime, 320, 0), "it ends when the aura cannot pay for another second");
        check(energy.getAura() == left, "and takes none of what little aura was left: " + energy.getAura() + " of " + left);
        check(!AuraVisual.showing(slime.getUUID()), "running dry takes the aura away");
        check(pressure.onCoolDown(0), "and starts the wait before the next use");
        int wait = pressure.getCoolDown(0);
        pressure.onRelease(slime, 320, 0, 0);
        check(pressure.getCoolDown(0) == wait, "letting go of the key afterwards changes nothing");

        // Let go while it is still going: the same ending.
        pressure.setCoolDown(0, 0);
        energy.setAura(max);
        pressure.onPressed(slime, 0, 0);
        check(pressure.onHeld(slime, 0, 0) && AuraVisual.showing(slime.getUUID()), "unleashed again");
        pressure.onRelease(slime, 1, 0, 0);
        check(!AuraVisual.showing(slime.getUUID()), "letting go takes the aura away");
        check(pressure.onCoolDown(0), "and starts the wait before the next use");
        ctx.runAfterDelay(6, () -> {
            check(zombie.getAttributeValue(Attributes.MOVEMENT_SPEED) == zombieSpeed, "the zombie has its speed back: " + zombie.getAttributeValue(Attributes.MOVEMENT_SPEED));
            ctx.succeed();
        });
    }

    // ---- the Living Armor race ----

    private static ServerPlayer armorPlayer(GameTestHelper ctx, String name, int id, int x, int z) {
        ServerPlayer p = FakePlayer.get(ctx.getLevel(), new com.mojang.authlib.GameProfile(new UUID(0, 0xc000 + id), name));
        Vec3 at = Vec3.atBottomCenterOf(ctx.absolutePos(new BlockPos(x, 2, z)));
        p.setPos(at.x, at.y, at.z);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        zavi.skillextras.ArmorLink.unequip(p.getUUID(), zavi.skillextras.ArmorLink.End.LEFT);
        zavi.skillextras.ArmorLink.takeOff(p);
        if (ctx.getLevel().getEntity(p.getUUID()) == null) {
            ctx.getLevel().addFreshEntity(p);
        }
        return p;
    }

    private static io.github.manasmods.manascore.race.api.ManasRace form(String name) {
        return zavi.skillextras.tensura.armor.ArmorRaces.BY_FORM.get(name).get();
    }

    private static io.github.manasmods.manascore.race.api.ManasRaceInstance raceOf(ServerPlayer p) {
        return RaceAPI.getRaceFrom(p).getRace().orElseThrow(() -> new GameTestAssertException("the test player has no race"));
    }

    /** The race is registered, on the selection screen's list, has the body its settings give it, and evolves along its tree. */
    static void armorRaceAndTree(GameTestHelper ctx) {
        check(zavi.skillextras.tensura.armor.ArmorRaces.BY_FORM.size() == 6, "six forms registered");
        for (String name : zavi.skillextras.tensura.armor.ArmorRaces.BY_FORM.keySet()) {
            check(RaceAPI.getRaceRegistry().get(zavi.skillextras.SkillExtras.id(name)) == form(name), name + " is in Tensura's race registry");
        }
        var lists = io.github.manasmods.manascore.config.ConfigRegistry.getConfig(io.github.manasmods.tensura.config.ReincarnationConfig.class).Races;
        check(lists.startingRaces.contains("tensura_skill_extras:living_armor"), "the Living Armor is among the races a new player picks from: " + lists.startingRaces);
        check(lists.startingRaces.contains("tensura:slime") && lists.startingRaces.contains("tensura:human"), "beside Tensura's own, which are all still there");
        check(lists.randomRaces.contains("tensura_skill_extras:living_armor") && lists.reincarnationRaces.contains("tensura_skill_extras:living_armor"),
                "and in the random and reincarnation lists");
        check(lists.startingRaces.stream().noneMatch(r -> r.contains("guardian") || r.contains("sovereign")), "its evolutions are not offered to start with");
        check(zavi.skillextras.Config.get().armorAddedToRaceList, "and that is remembered, so it is only added once");

        ServerPlayer p = armorPlayer(ctx, "Plate", 1, 4, 4);
        double health = 20, resist = 0;
        check(RaceAPI.getRaceFrom(p).setRace(form("living_armor"), false), "a player can be made a Living Armor");
        check(zavi.skillextras.tensura.armor.ArmorEnergy.armorRace(p).isPresent(), "and is known as one");
        check(p.getMaxHealth() == health + 10, "it has 10 more health than a human: " + p.getMaxHealth());
        check(near(p.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), resist + 0.3), "is hard to knock back");
        check(p.getAttributeValue(Attributes.ARMOR) == 12, "has 12 armour of its own, which its wearer's is a share of: " + p.getAttributeValue(Attributes.ARMOR));
        check(near(p.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.09), "and is slow: " + p.getAttributeValue(Attributes.MOVEMENT_SPEED));
        check(SkillAPI.getSkillsFrom(p).getSkill(io.github.manasmods.tensura.registry.skill.IntrinsicSkills.BODY_ARMOR.get()).isPresent(), "born with Body Armor");
        var race = (io.github.manasmods.tensura.race.TensuraRace) form("living_armor");
        check(race.getMinBaseAura() == 200 && race.getMaxBaseMagicule() == 2250, "little aura, a lot of magicules: " + race.getMinBaseAura() + ", " + race.getMaxBaseMagicule());
        check(race.getName() != null && race.getRaceDescription() != null, "it has a name and a description");

        var next = raceOf(p).getNextEvolutions(p);
        check(next.size() == 2 && next.contains(form("guardian_armor")) && next.contains(form("cursed_armor")), "it can become a Guardian or a Cursed armour: " + next.size());
        check(form("guardian_armor").getNextEvolutions(raceOf(p), p).equals(java.util.List.of(form("fortress_armor"))), "Guardian leads to Fortress");
        check(form("cursed_armor").getNextEvolutions(raceOf(p), p).equals(java.util.List.of(form("berserker_armor"))), "Cursed leads to Berserker");
        check(form("fortress_armor").getNextEvolutions(raceOf(p), p).equals(java.util.List.of(form("sovereign_armor")))
                && form("berserker_armor").getNextEvolutions(raceOf(p), p).equals(java.util.List.of(form("sovereign_armor"))), "both branches end in Sovereign");
        check(form("sovereign_armor").getNextEvolutions(raceOf(p), p).isEmpty() && form("sovereign_armor").getPreviousEvolutions(raceOf(p), p).size() == 2, "which is the last");

        // Evolving into a Guardian needs 10000 EP (60 of the 100) and 20 minutes worn (the other 40).
        EnergyHelper.setMaxAura(p, 100);
        EnergyHelper.setMaxMagicule(p, 100);
        check(raceOf(p).getEvolutionProgress(p, form("guardian_armor")) < 5, "nowhere near a Guardian to begin with: " + raceOf(p).getEvolutionProgress(p, form("guardian_armor")));
        EnergyHelper.setMaxAura(p, 5000);
        EnergyHelper.setMaxMagicule(p, 5000);
        check(near(raceOf(p).getEvolutionProgress(p, form("guardian_armor")), 60), "with the EP, 60 of 100: " + raceOf(p).getEvolutionProgress(p, form("guardian_armor")));
        raceOf(p).getOrCreateTag().putInt("wornSeconds", 10 * 60);
        check(near(raceOf(p).getEvolutionProgress(p, form("guardian_armor")), 80), "half the time worn, 80: " + raceOf(p).getEvolutionProgress(p, form("guardian_armor")));
        raceOf(p).getOrCreateTag().putInt("wornSeconds", 20 * 60);
        check(near(raceOf(p).getEvolutionProgress(p, form("guardian_armor")), 100), "all of it, 100");
        check(raceOf(p).getEvolutionProgress(p, form("sovereign_armor")) < 100, "a Sovereign needs far more, and an awakening");

        check(io.github.manasmods.tensura.race.RaceHelper.evolveRace(p, form("guardian_armor"), true, false), "it evolves into a Guardian");
        check(raceOf(p).getRace() == form("guardian_armor"), "and is one");
        check(p.getMaxHealth() == health + 20 && p.getAttributeValue(Attributes.ARMOR) == 20 && p.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 8,
                "with a Guardian's body: " + p.getMaxHealth() + " health, " + p.getAttributeValue(Attributes.ARMOR) + " armour");
        check(raceOf(p).getTag().getInt("wornSeconds") == 20 * 60, "its time worn carries over");
        check(SkillAPI.getSkillsFrom(p).getSkill(io.github.manasmods.tensura.registry.skill.ResistanceSkills.PHYSICAL_ATTACK_RESISTANCE.get()).isPresent(), "and a Guardian's resistance");
        check(!io.github.manasmods.tensura.race.RaceHelper.evolveRace(p, form("berserker_armor"), true, false), "a Guardian cannot jump to the other branch");
        ctx.succeed();
    }

    /** Worn: the armour pays magicules each second, the two share their aura, time worn is counted, and an empty armour falls off alive. */
    static void armorEnergy(GameTestHelper ctx) {
        ServerPlayer armor = armorPlayer(ctx, "Giver", 2, 3, 3);
        ServerPlayer wearer = armorPlayer(ctx, "Taker", 3, 4, 4);
        RaceAPI.getRaceFrom(armor).setRace(form("living_armor"), false);
        RaceAPI.getRaceFrom(wearer).setRace(TensuraRaces.HUMAN.get(), false);
        var race = zavi.skillextras.tensura.armor.ArmorEnergy.armorRace(armor).orElseThrow();
        IExistence mine = TensuraStorages.getExistenceFrom(armor), theirs = TensuraStorages.getExistenceFrom(wearer);
        EnergyHelper.setMaxAura(armor, 100);
        EnergyHelper.setMaxAura(wearer, 300);
        EnergyHelper.setMaxMagicule(armor, 1000);
        mine.setAura(100);
        theirs.setAura(0);
        mine.setMagicule(12);
        raceOf(armor).getOrCreateTag().putInt("wornSeconds", 0);

        check(zavi.skillextras.ArmorLink.equip(armor, wearer, race.worn()), "worn");
        var link = zavi.skillextras.ArmorLink.linkOfArmor(armor.getUUID());
        check(wearer.getAttributeValue(Attributes.ARMOR) == 6 && wearer.getMaxHealth() == 24.5, "the wearer has half the armour's 12 armour and 15% of its 30 health: "
                + wearer.getAttributeValue(Attributes.ARMOR) + ", " + wearer.getMaxHealth());
        zavi.skillextras.tensura.armor.ArmorEnergy.second(link);
        check(mine.getMagicule() == 9, "a second costs the armour 0.3% of its 1000 magicules: " + mine.getMagicule());
        check(near(mine.getAura(), 25) && near(theirs.getAura(), 75), "100 aura between a pool of 100 and one of 300: " + mine.getAura() + " and " + theirs.getAura());
        check(raceOf(armor).getTag().getInt("wornSeconds") == 1 && raceOf(armor).getTag().getInt("timesWorn") == 1, "one second worn and one wearing are counted");

        // Aura over a maximum stays with its owner; only what fits is shared, and nobody is pushed over.
        mine.setAura(0);
        theirs.setAura(400);
        zavi.skillextras.tensura.armor.ArmorEnergy.second(link);
        check(mine.getMagicule() == 6, "another 3 magicules: " + mine.getMagicule());
        check(near(mine.getAura(), 75) && near(theirs.getAura(), 325), "300 that fits is shared, 100 over stays: " + mine.getAura() + " and " + theirs.getAura());
        check(mine.getAura() <= 100, "the armour is not filled past its own maximum");

        // Out of magicules: the wearer pays, three times over, and is told.
        EnergyHelper.setMaxMagicule(wearer, 1000);
        theirs.setMagicule(40);
        mine.setMagicule(2);
        zavi.skillextras.tensura.armor.ArmorEnergy.second(link);
        check(zavi.skillextras.ArmorLink.worn(armor.getUUID()), "the armour has run dry but is still worn");
        check(mine.getMagicule() == 2 && theirs.getMagicule() == 31, "its wearer paid 9 for its 3: armour " + mine.getMagicule() + ", wearer " + theirs.getMagicule());
        check(link.wearerPaying, "and that is known");
        zavi.skillextras.tensura.armor.ArmorEnergy.second(link);
        check(theirs.getMagicule() == 22, "and again: " + theirs.getMagicule());
        theirs.setMagicule(5);
        zavi.skillextras.tensura.armor.ArmorEnergy.second(link);
        check(!zavi.skillextras.ArmorLink.worn(armor.getUUID()), "when the wearer cannot pay either, it falls off");
        check(mine.getMagicule() == 2 && theirs.getMagicule() == 5 && armor.isAlive() && wearer.isAlive(), "nobody is emptied or hurt: " + mine.getMagicule() + ", " + theirs.getMagicule());

        // Unworn, an armour gets its magicules back by the share: half a percent of its maximum a second.
        zavi.skillextras.tensura.armor.ArmorEnergy.recover(armor);
        check(mine.getMagicule() == 7, "resting gives the armour 0.5% of its 1000 back: " + mine.getMagicule());
        mine.setMagicule(998);
        zavi.skillextras.tensura.armor.ArmorEnergy.recover(armor);
        check(mine.getMagicule() == 1000, "never past its maximum");
        theirs.setMagicule(5);
        zavi.skillextras.tensura.armor.ArmorEnergy.recover(wearer);
        check(theirs.getMagicule() == 5, "and only an armour rests so");
        check(wearer.getAttributeValue(Attributes.ARMOR) == 0 && !armor.isSpectator(), "and both are as before");

        // A Berserker also burns half a percent of its wearer's aura a second.
        RaceAPI.getRaceFrom(armor).setRace(form("berserker_armor"), false);
        EnergyHelper.setMaxAura(armor, 100);
        EnergyHelper.setMaxMagicule(armor, 1000);
        mine.setMagicule(1000);
        mine.setAura(100);
        theirs.setAura(300);
        check(zavi.skillextras.ArmorLink.equip(armor, wearer, zavi.skillextras.tensura.armor.ArmorEnergy.armorRace(armor).orElseThrow().worn()), "worn as a Berserker");
        zavi.skillextras.tensura.armor.ArmorEnergy.second(zavi.skillextras.ArmorLink.linkOfArmor(armor.getUUID()));
        check(near(mine.getAura() + theirs.getAura(), 398.5), "1.5 aura (0.5% of the wearer's 300) burnt between them: " + (mine.getAura() + theirs.getAura()));
        check(mine.getMagicule() == 996, "and 0.4% of its magicules: " + mine.getMagicule());

        // Stop being a Living Armor while worn: it falls off.
        RaceAPI.getRaceFrom(armor).setRace(TensuraRaces.HUMAN.get(), false);
        zavi.skillextras.tensura.armor.ArmorEnergy.second(zavi.skillextras.ArmorLink.linkOfArmor(armor.getUUID()));
        check(!zavi.skillextras.ArmorLink.worn(armor.getUUID()), "someone who is no longer an armour cannot stay worn");
        ctx.succeed();
    }

    /** The armour's own skills: learnt by EP, by times put on and by time worn; only an armour keeps them. */
    static void armorSkillsLearnt(GameTestHelper ctx) {
        ServerPlayer armor = armorPlayer(ctx, "Learner", 6, 4, 4);
        RaceAPI.getRaceFrom(armor).setRace(form("living_armor"), false);
        Skills skills = SkillAPI.getSkillsFrom(armor);
        var all = zavi.skillextras.tensura.armor.ArmorSkills.BY_KEY;
        check(all.size() == 5, "five skills registered");
        EnergyHelper.setMaxAura(armor, 500);
        EnergyHelper.setMaxMagicule(armor, 500);
        raceOf(armor).getOrCreateTag().putInt("wornSeconds", 0);
        raceOf(armor).getOrCreateTag().putInt("timesWorn", 0);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(all.values().stream().noneMatch(s -> skills.getSkill(s.get()).isPresent()), "a new armour has none of them");

        EnergyHelper.setMaxAura(armor, 1000);
        EnergyHelper.setMaxMagicule(armor, 1000);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(skills.getSkill(all.get("reinforce").get()).isPresent(), "at 2000 EP it learns Reinforce");
        check(skills.getSkill(all.get("mend").get()).isEmpty() && skills.getSkill(all.get("soul_bond").get()).isEmpty(), "and nothing else yet");
        ManasSkillInstance reinforce = skills.getSkill(all.get("reinforce").get()).get();
        check(reinforce.getMastery() >= 0 && !reinforce.isToggled() && reinforce.canBeToggled(armor), "ready to use, a switch, and off to begin with");

        EnergyHelper.setMaxAura(armor, 25000);
        EnergyHelper.setMaxMagicule(armor, 25000);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(skills.getSkill(all.get("mend").get()).isPresent() && skills.getSkill(all.get("overdrive").get()).isPresent(), "more EP brings Mend (10000) and Overdrive (50000)");
        check(skills.getSkill(all.get("soul_bond").get()).isEmpty() && skills.getSkill(all.get("aegis").get()).isEmpty(), "but EP alone never brings the two that are earned by being worn");

        raceOf(armor).getOrCreateTag().putInt("timesWorn", 9);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(skills.getSkill(all.get("soul_bond").get()).isEmpty(), "nine wearings are not ten");
        raceOf(armor).getOrCreateTag().putInt("timesWorn", 10);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(skills.getSkill(all.get("soul_bond").get()).isPresent(), "the tenth wearing brings Soul Bond");
        raceOf(armor).getOrCreateTag().putInt("wornSeconds", 30 * 60);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(skills.getSkill(all.get("aegis").get()).isPresent(), "thirty minutes worn bring Aegis");

        // A worn armour is a spectator, whom Tensura lets touch no skill: these skills let an armour.
        armor.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        check(reinforce.canInteractSkill(armor), "an armour can flip its switches from inside its wearer");
        armor.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);

        RaceAPI.getRaceFrom(armor).setRace(TensuraRaces.HUMAN.get(), false);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(all.values().stream().noneMatch(s -> skills.getSkill(s.get()).isPresent()), "someone who is not an armour keeps none of them");
        check(zavi.skillextras.tensura.armor.ArmorSkills.ARTS.values().stream().noneMatch(a -> skills.getSkill(a.get()).isPresent()), "nor any art");
        armor.discard();
        ctx.succeed();
    }

    /** Switched on and worn, the skills do their good and cost a share of the armour's magicules; the wearer pays 3 times over when the armour cannot; then they switch off. */
    static void armorSkillsUsed(GameTestHelper ctx) {
        ServerPlayer armor = armorPlayer(ctx, "Helper", 7, 3, 3);
        ServerPlayer wearer = armorPlayer(ctx, "Helped", 8, 4, 4);
        RaceAPI.getRaceFrom(armor).setRace(form("living_armor"), false);
        RaceAPI.getRaceFrom(wearer).setRace(TensuraRaces.HUMAN.get(), false);
        IExistence mine = TensuraStorages.getExistenceFrom(armor), theirs = TensuraStorages.getExistenceFrom(wearer);
        EnergyHelper.setMaxAura(armor, 50000);
        EnergyHelper.setMaxMagicule(armor, 50000);
        raceOf(armor).getOrCreateTag().putInt("timesWorn", 10);
        raceOf(armor).getOrCreateTag().putInt("wornSeconds", 30 * 60);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        Skills skills = SkillAPI.getSkillsFrom(armor);
        var all = zavi.skillextras.tensura.armor.ArmorSkills.BY_KEY;
        check(all.values().stream().allMatch(s -> skills.getSkill(s.get()).isPresent()), "the armour has all five support skills");
        EnergyHelper.setMaxAura(wearer, 1000);
        EnergyHelper.setMaxMagicule(wearer, 100000);
        mine.setAura(0);
        theirs.setAura(0);
        mine.setMagicule(10000);
        theirs.setMagicule(100000);

        check(zavi.skillextras.ArmorLink.equip(armor, wearer, zavi.skillextras.tensura.armor.ArmorEnergy.armorRace(armor).orElseThrow().worn()), "worn");
        var link = zavi.skillextras.ArmorLink.linkOfArmor(armor.getUUID());
        double speed = wearer.getAttributeValue(Attributes.MOVEMENT_SPEED);
        zavi.skillextras.tensura.armor.ArmorEnergy.second(link);
        check(mine.getMagicule() == 9850 && wearer.getAttributeValue(Attributes.ARMOR) == 6,
                "with nothing switched on, only the wearing is paid for (0.3% of 50000), and only the form helps: " + mine.getMagicule());

        for (String key : java.util.List.of("reinforce", "mend", "overdrive", "soul_bond", "aegis")) {
            ManasSkillInstance skill = skills.getSkill(all.get(key).get()).get();
            skill.setToggled(true);
            skill.onToggleOn(armor);
        }
        wearer.setHealth(10f);
        zavi.skillextras.tensura.armor.ArmorEnergy.second(link);
        check(near(mine.getMagicule(), 9850 - 650), "all five on cost 0.3 + 0.1 + 0.2 + 0.3 + 0.15 + 0.25 percent a second: " + mine.getMagicule());
        check(near(wearer.getAttributeValue(Attributes.ARMOR), 9.6) && wearer.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 0,
                "Reinforce: 30% more of the armour's 12 armour: " + wearer.getAttributeValue(Attributes.ARMOR));
        check(near(wearer.getHealth(), 10.9), "Mend: 3% of the armour's 30 health back: " + wearer.getHealth());
        check(near(wearer.getAttributeValue(Attributes.MOVEMENT_SPEED), speed / 0.95 * 1.10), "Overdrive: 15% faster, less the armour's 5%: " + wearer.getAttributeValue(Attributes.MOVEMENT_SPEED) + " from " + speed);
        check(near(mine.getAura() + theirs.getAura(), 20), "Soul Bond: 2% of the wearer's 1000 aura, shared between them: " + (mine.getAura() + theirs.getAura()));
        // The armour runs dry: the wearer pays 3 x 650 a second.
        mine.setMagicule(100);
        theirs.setMagicule(5000);
        zavi.skillextras.tensura.armor.ArmorEnergy.second(link);
        check(mine.getMagicule() == 100 && near(theirs.getMagicule(), 5000 - 1950), "the wearer pays three times the armour's 650: " + theirs.getMagicule());
        check(link.wearerPaying && near(wearer.getAttributeValue(Attributes.ARMOR), 9.6), "and still has the skills' good");
        // Now the wearer cannot pay for the skills either: they switch off, and the wearer pays for the wearing alone (3 x 150).
        theirs.setMagicule(1000);
        zavi.skillextras.tensura.armor.ArmorEnergy.second(link);
        check(all.values().stream().noneMatch(s -> skills.getSkill(s.get()).get().isToggled()), "the skills switch off when neither can pay for them");
        check(zavi.skillextras.ArmorLink.worn(armor.getUUID()) && mine.getMagicule() == 100 && near(theirs.getMagicule(), 550),
                "the wearing goes on, paid for by the wearer: " + mine.getMagicule() + ", " + theirs.getMagicule());
        check(wearer.getAttributeValue(Attributes.ARMOR) == 6, "without the skills' good");
        zavi.skillextras.ArmorLink.takeOff(wearer);

        // Aegis, on a zombie (a simulated player cannot be hurt): part of each blow does not land, and the armour takes its share half as hard again.
        ManasSkillInstance aegis = skills.getSkill(all.get("aegis").get()).get();
        aegis.setToggled(true);
        mine.setMagicule(10000);
        Zombie zombie = ctx.spawn(EntityType.ZOMBIE, new BlockPos(5, 2, 5));
        zombie.setNoAi(true);
        check(zavi.skillextras.ArmorLink.equip(armor, zombie, zavi.skillextras.tensura.armor.ArmorEnergy.armorRace(armor).orElseThrow().worn()), "worn by a zombie");
        var worn = zavi.skillextras.ArmorLink.linkOfArmor(armor.getUUID());
        zavi.skillextras.tensura.armor.ArmorEnergy.second(worn);
        check(near(mine.getMagicule(), 10000 - 275), "the wearing and Aegis cost 0.3 + 0.25 percent: " + mine.getMagicule());
        float had = zombie.getHealth(), plate = armor.getHealth();
        zombie.invulnerableTime = 0;
        zombie.hurt(ctx.getLevel().damageSources().magic(), 10f);
        check(near(had - zombie.getHealth(), 6.5) && near(plate - armor.getHealth(), 3), "Aegis: of a blow of 10, 1.5 does not land and the armour takes its 2 as 3: wearer lost "
                + (had - zombie.getHealth()) + ", armour " + (plate - armor.getHealth()));
        zavi.skillextras.tensura.armor.ArmorEnergy.second(worn);
        check(raceOf(armor).getTag().getInt("damageTaken") == 3, "and what it took for its wearer is counted: " + raceOf(armor).getTag().getInt("damageTaken"));
        zavi.skillextras.ArmorLink.takeOff(zombie);
        armor.discard();
        wearer.discard();
        ctx.succeed();
    }

    /** The arts: learnt each by its own mark, usable only from inside a wearer, paid for by the share, with their waits. */
    static void armorArtsUsed(GameTestHelper ctx) {
        ServerPlayer armor = armorPlayer(ctx, "Caster", 9, 3, 3);
        RaceAPI.getRaceFrom(armor).setRace(form("living_armor"), false);
        Skills skills = SkillAPI.getSkillsFrom(armor);
        var arts = zavi.skillextras.tensura.armor.ArmorSkills.ARTS;
        check(arts.size() == 6, "six arts registered");
        EnergyHelper.setMaxAura(armor, 500);
        EnergyHelper.setMaxMagicule(armor, 500);
        var tag = raceOf(armor).getOrCreateTag();
        tag.putInt("wornSeconds", 0);
        tag.putInt("timesWorn", 0);
        tag.putInt("damageTaken", 0);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(arts.values().stream().noneMatch(a -> skills.getSkill(a.get()).isPresent()), "a new armour has none of them");
        tag.putInt("timesWorn", 1);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(skills.getSkill(arts.get("transfusion").get()).isPresent(), "the first wearing brings Blood Transfusion");
        check(skills.getSkill(arts.get("empower").get()).isEmpty() && skills.getSkill(arts.get("purge").get()).isEmpty(), "and nothing else yet");
        EnergyHelper.setMaxAura(armor, 10000);
        EnergyHelper.setMaxMagicule(armor, 10000);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(skills.getSkill(arts.get("empower").get()).isPresent() && skills.getSkill(arts.get("aura_burst").get()).isPresent(), "EP brings Empower (5000) and Aura Burst (20000)");
        tag.putInt("wornSeconds", 15 * 60);
        tag.putInt("damageTaken", 499);
        tag.putInt("timesWorn", 24);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(skills.getSkill(arts.get("bulwark").get()).isPresent(), "fifteen minutes worn bring Bulwark");
        check(skills.getSkill(arts.get("retribution").get()).isEmpty() && skills.getSkill(arts.get("purge").get()).isEmpty(), "499 damage and 24 wearings are not enough");
        tag.putInt("damageTaken", 500);
        tag.putInt("timesWorn", 25);
        zavi.skillextras.tensura.armor.ArmorSkills.check(armor);
        check(arts.values().stream().allMatch(a -> skills.getSkill(a.get()).isPresent()), "500 damage taken bring Retribution, 25 wearings Purge: all six");

        ManasSkillInstance bulwark = skills.getSkill(arts.get("bulwark").get()).get();
        ManasSkillInstance blood = skills.getSkill(arts.get("transfusion").get()).get();
        IExistence mine = TensuraStorages.getExistenceFrom(armor);
        mine.setMagicule(10000);

        // Unworn: pressing it does nothing and costs nothing.
        bulwark.onPressed(armor, 0, 0);
        check(mine.getMagicule() == 10000 && !bulwark.onCoolDown(0), "an art pressed by an armour nobody wears does nothing");

        Zombie wearer = ctx.spawn(EntityType.ZOMBIE, new BlockPos(5, 2, 5));
        wearer.setNoAi(true);
        check(zavi.skillextras.ArmorLink.equip(armor, wearer, zavi.skillextras.tensura.armor.ArmorEnergy.armorRace(armor).orElseThrow().worn()), "worn");
        var link = zavi.skillextras.ArmorLink.linkOfArmor(armor.getUUID());
        int now = ctx.getLevel().getServer().getTickCount();
        check(armor.isSpectator() && bulwark.canActivateSkill(armor, 0) && bulwark.canInteractSkill(armor),
                "a worn armour is a spectator, and its arts let it use them all the same");
        check(!skills.getSkill(TensuraHook.AURA_PRESSURE.get()).isPresent(), "(it has no other skill to compare with here)");

        bulwark.onPressed(armor, 0, 0);
        check(link.arts.bulwark(now), "Bulwark, pressed from inside, is up");
        check(near(mine.getMagicule(), 10000 - 400), "for 4% of the armour's magicules: " + mine.getMagicule());
        check(bulwark.onCoolDown(0) && bulwark.getCoolDown(0) == 30, "and must wait 30 seconds: " + bulwark.getCoolDown(0));

        wearer.setHealth(8f);
        float plate = armor.getHealth();
        check(blood.onHeld(armor, 0, 0), "Blood Transfusion, held");
        check(near(plate - armor.getHealth(), armor.getMaxHealth() * 0.05) && near(wearer.getHealth(), 8 + armor.getMaxHealth() * 0.05),
                "a twentieth of the armour's health goes to the wearer: armour lost " + (plate - armor.getHealth()) + ", wearer has " + wearer.getHealth());
        check(near(mine.getMagicule(), 10000 - 400 - 10), "for 0.1% a second: " + mine.getMagicule());
        check(blood.onHeld(armor, 7, 0) && near(wearer.getHealth(), 8 + armor.getMaxHealth() * 0.05), "nothing more until the next second");
        wearer.setHealth(wearer.getMaxHealth());
        check(!blood.onHeld(armor, 20, 0), "and it stops by itself when the wearer is whole");
        blood.onRelease(armor, 21, 0, 0);
        check(blood.onCoolDown(0), "letting go starts its wait");

        // Out of magicules, wearer too: the art is refused and nothing happens.
        ManasSkillInstance burst = skills.getSkill(arts.get("aura_burst").get()).get();
        mine.setMagicule(5);
        TensuraStorages.getExistenceFrom(wearer).setMagicule(0.5);
        burst.onPressed(armor, 0, 0);
        check(!burst.onCoolDown(0) && link.arts.combos.isEmpty(), "an art neither can pay for is not used");
        zavi.skillextras.ArmorLink.takeOff(wearer);
        armor.discard();
        ctx.succeed();
    }

    /** The race ability itself: look at a player, press it, they say yes; press it again to step out. */
    static void armorAbility(GameTestHelper ctx) {
        ServerPlayer armor = armorPlayer(ctx, "Looker", 4, 4, 2);
        ServerPlayer target = armorPlayer(ctx, "Lookedat", 5, 4, 5);
        RaceAPI.getRaceFrom(armor).setRace(form("living_armor"), false);
        RaceAPI.getRaceFrom(target).setRace(TensuraRaces.HUMAN.get(), false);
        EnergyHelper.setMaxMagicule(armor, 1000);
        TensuraStorages.getExistenceFrom(armor).setMagicule(1000);

        armor.setYRot(180f);   // looking north, away from the other player
        armor.setYHeadRot(180f);
        armor.setXRot(0f);
        raceOf(armor).onActivateAbility(armor);
        check(!zavi.skillextras.ArmorLink.answer(target, true), "looking away, nobody is asked");

        armor.setYRot(0f);     // looking south, straight at them
        armor.setYHeadRot(0f);
        TensuraStorages.getExistenceFrom(armor).setMagicule(1);
        raceOf(armor).onActivateAbility(armor);
        check(!zavi.skillextras.ArmorLink.answer(target, true), "without the magicules for a second of it, nobody is asked");

        TensuraStorages.getExistenceFrom(armor).setMagicule(1000);
        raceOf(armor).onActivateAbility(armor);
        check(!zavi.skillextras.ArmorLink.worn(armor.getUUID()), "pressing the key only asks");
        check(zavi.skillextras.ArmorLink.answer(target, true), "the player looked at was asked, and says yes");
        check(zavi.skillextras.ArmorLink.linkOfWearer(target.getUUID()) != null, "and wears the armour");
        raceOf(armor).onActivateAbility(armor);
        check(!zavi.skillextras.ArmorLink.worn(armor.getUUID()), "pressing it again steps out");
        target.discard();
        ctx.succeed();
    }

    private static void ep(net.minecraft.world.entity.LivingEntity who, double aura, double magicule) {
        EnergyHelper.setMaxAura(who, aura);
        EnergyHelper.setMaxMagicule(who, magicule);
        IExistence energy = TensuraStorages.getExistenceFrom(who);
        energy.setAura(aura);
        energy.setMagicule(magicule);
    }

    /** Possession: weak mobs at once, near-equals and stronger by a battle, the far stronger and bosses never. */
    static void possessionByEp(GameTestHelper ctx) {
        var P = zavi.skillextras.tensura.Possession.class;
        ServerPlayer daemon = armorPlayer(ctx, "Daemon", 40, 2, 2);
        check(RaceAPI.getRaceFrom(daemon).setRace(TensuraRaces.LESSER_DAEMON.get(), false), "could not make the test player a lesser daemon");
        ep(daemon, 1000, 7000);
        var skill = io.github.manasmods.tensura.registry.skill.IntrinsicSkills.POSSESSION.get();
        Skills skills = SkillAPI.getSkillsFrom(daemon);
        if (skills.getSkill(skill).isEmpty()) {
            io.github.manasmods.tensura.ability.SkillHelper.learnSkill(daemon, new io.github.manasmods.tensura.ability.TensuraSkillInstance(skill));
        }
        check(skills.getSkill(skill).isPresent(), "the daemon has Possession");
        skills.getSkill(skill).get().setCoolDowns(0);
        zavi.skillextras.tensura.Possession.second();
        var settings = io.github.manasmods.tensura.ability.skill.intrinsic.PossessionSkill.CONFIG;
        check(settings.epMultiplier == 2.0, "Tensura's quarter is raised to the top of our range: " + settings.epMultiplier);
        var event = io.github.manasmods.tensura.event.TensuraEntityEvents.POSSESSION_EVENT;
        IExistence mine = TensuraStorages.getExistenceFrom(daemon);

        net.minecraft.world.entity.LivingEntity wolf = mob(ctx, "tensura:direwolf");
        wolf.setPos(daemon.getX() + 2, daemon.getY(), daemon.getZ());
        ctx.getLevel().addFreshEntity(wolf);

        // 3,000 EP against 8,000: under half, possessed at once. Tensura's own quarter would have refused it.
        ep(wolf, 500, 2500);
        check(!io.github.manasmods.tensura.ability.skill.intrinsic.PossessionSkill.canPossess(wolf, daemon, skill, settings.resistanceMultiplier, settings.hpMultiplier,
                settings.shpMultiplier, 0.25, true), "Tensura's quarter rule refused a 3,000 EP wolf");
        check(io.github.manasmods.tensura.ability.skill.intrinsic.PossessionSkill.canPossess(wolf, daemon, skill, settings.resistanceMultiplier, settings.hpMultiplier,
                settings.shpMultiplier, settings.epMultiplier, true), "now Tensura lets it through");
        check(zavi.skillextras.tensura.Possession.band(wolf, daemon) == zavi.skillextras.tensura.Possession.Band.INSTANT
                && !event.invoker().possess(wolf, daemon).isFalse() && !zavi.skillextras.PossessionDuel.in(daemon), "and so do we, with no battle");

        // 17,000 EP: over twice ours. Never, however hurt or drained.
        ep(wolf, 1000, 16000);
        wolf.setHealth(wolf.getMaxHealth() * 0.05f);
        TensuraStorages.getExistenceFrom(wolf).setMagicule(10);
        check(zavi.skillextras.tensura.Possession.band(wolf, daemon) == zavi.skillextras.tensura.Possession.Band.TOO_STRONG
                && event.invoker().possess(wolf, daemon).isFalse() && !zavi.skillextras.PossessionDuel.in(daemon), "a mob with over twice the EP is refused, however hurt");
        wolf.setHealth(wolf.getMaxHealth());

        // a boss with next to no EP is still a boss; an ordinary game's mob is still easy
        net.minecraft.world.entity.LivingEntity boss = mob(ctx, "tensura:orc_lord");
        ep(boss, 10, 10);
        check(zavi.skillextras.tensura.Possession.band(boss, daemon) == zavi.skillextras.tensura.Possession.Band.BOSS && event.invoker().possess(boss, daemon).isFalse(),
                "a boss is never possessed");
        check(zavi.skillextras.tensura.Possession.band(EntityType.ZOMBIE.create(ctx.getLevel()), daemon) == zavi.skillextras.tensura.Possession.Band.INSTANT,
                "a zombie is possessed at once");

        // 8,000 EP: an equal. Pressing Possession starts a battle instead; giving up costs a fifth and locks the skill.
        ep(wolf, 1000, 7000);
        mine.setSpiritualForm(true);
        mine.setSpiritualHealth(daemon.getAttributeValue(TensuraAttributes.MAX_SPIRITUAL_HEALTH));
        double spirit = mine.getSpiritualHealth();
        check(zavi.skillextras.tensura.Possession.band(wolf, daemon) == zavi.skillextras.tensura.Possession.Band.DUEL, "an equal is fought for");
        check(event.invoker().possess(wolf, daemon).isFalse(), "the possession itself does not happen yet");
        var duel = zavi.skillextras.PossessionDuel.of(daemon);
        check(duel != null && Math.abs(duel.ratio - 1.0) < 0.01, "a battle has begun, at even odds");
        zavi.skillextras.PossessionDuel.act(daemon, zavi.skillextras.PossessionDuel.Move.FLEE);
        check(near(mine.getMagicule(), 7000 - 1400), "losing costs 20% of the greatest magicules: " + mine.getMagicule());
        check(spirit > 1 && mine.getSpiritualHealth() < spirit && mine.getSpiritualHealth() >= 1, "and of spiritual health, never all: " + spirit + " to " + mine.getSpiritualHealth());
        check(skills.getSkill(skill).get().onCoolDown(0), "and Possession is spent for a while");
        check(wolf.isAlive() && mine.isSpiritualForm(), "the wolf lives and the daemon is still out of its body");
        mine.setMagicule(0.5);
        zavi.skillextras.PossessionDuel.start(daemon, wolf, 1.0, daemon.getRandom(), zavi.skillextras.tensura.Possession.OUTCOME);
        zavi.skillextras.PossessionDuel.act(daemon, zavi.skillextras.PossessionDuel.Move.FLEE);
        check(mine.getMagicule() == 0.5, "someone with next to no magicules is not taken to nothing");

        // and a battle won really possesses, by Tensura's own hand
        ep(daemon, 1000, 7000);
        net.minecraft.util.RandomSource sure = new net.minecraft.world.level.levelgen.LegacyRandomSource(0L) {
            @Override
            public double nextDouble() {
                return 0;
            }
        };
        check(zavi.skillextras.PossessionDuel.start(daemon, wolf, 1.0, sure, zavi.skillextras.tensura.Possession.OUTCOME) != null, "a second battle begins");
        zavi.skillextras.PossessionDuel.act(daemon, zavi.skillextras.PossessionDuel.Move.POSSESS);
        check(!mine.isSpiritualForm(), "the winner is in a body again");
        check(!wolf.isAlive() || wolf.isRemoved(), "and the wolf's own soul is gone");
        check(daemon.distanceTo(wolf) < 1.5, "the daemon stands where the wolf stood");
        ctx.succeed();
    }

    private static net.minecraft.world.entity.LivingEntity mob(GameTestHelper ctx, String id) {
        return (net.minecraft.world.entity.LivingEntity) net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                .get(net.minecraft.resources.ResourceLocation.parse(id)).create(ctx.getLevel());
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6 * Math.max(1, Math.abs(b));
    }
}
