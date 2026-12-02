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

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6 * Math.max(1, Math.abs(b));
    }
}
