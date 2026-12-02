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
        check(slime.getAttribute(TensuraAttributes.AURA_REGENERATION_MULTIPLIER).getModifier(EnergyRegenerationSkill.MODIFIER) == null,
                "and the regeneration bonus went with the skill");

        ServerPlayer human = player(ctx, "Humey", 2);
        check(RaceAPI.getRaceFrom(human).setRace(TensuraRaces.HUMAN.get(), false), "could not make the second test player human");
        SlimeOnly.check(human);
        check(SkillAPI.getSkillsFrom(human).getSkill(TensuraHook.AURA_PRESSURE.get()).isEmpty(), "a human is not given Aura Pressure");
        ctx.succeed();
    }

    /** Energy Regeneration doubles both regenerations while on, triples them once mastered, and gives nothing while off. */
    static void regeneration(GameTestHelper ctx) {
        ServerPlayer slime = player(ctx, "Regen", 3);
        RaceAPI.getRaceFrom(slime).setRace(TensuraRaces.SLIME.get(), false);
        double aura = slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER);
        double magicule = slime.getAttributeValue(TensuraAttributes.MAGICULE_REGENERATION_MULTIPLIER);
        SlimeOnly.check(slime);
        ManasSkillInstance regen = SkillAPI.getSkillsFrom(slime).getSkill(TensuraHook.ENERGY_REGENERATION.get()).get();
        check(regen.canBeToggled(slime), "it can be switched");
        check(near(slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER), aura * 2), "aura comes back twice as fast: "
                + slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER) + " from " + aura);
        check(near(slime.getAttributeValue(TensuraAttributes.MAGICULE_REGENERATION_MULTIPLIER), magicule * 2), "magicules come back twice as fast: "
                + slime.getAttributeValue(TensuraAttributes.MAGICULE_REGENERATION_MULTIPLIER) + " from " + magicule);

        regen.setToggled(false);
        regen.onToggleOff(slime);
        check(near(slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER), aura)
                && near(slime.getAttributeValue(TensuraAttributes.MAGICULE_REGENERATION_MULTIPLIER), magicule), "switched off, both are as they were");
        regen.onTick(slime);
        check(near(slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER), aura), "and stay so while it ticks switched off");

        regen.setToggled(true);
        regen.onToggleOn(slime);
        regen.setMastery(regen.getMaxMastery());
        regen.onTick(slime);
        check(regen.isMastered(slime), "mastered");
        check(near(slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER), aura * 3), "mastered, aura comes back three times as fast: "
                + slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER));

        // A death gives the player a fresh set of attributes: the next tick of the skill puts the bonus back.
        slime.getAttribute(TensuraAttributes.AURA_REGENERATION_MULTIPLIER).removeModifier(EnergyRegenerationSkill.MODIFIER);
        regen.onTick(slime);
        check(near(slime.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER), aura * 3), "the bonus is put back if it is lost");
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
        check(max == 10000, "the test slime has 10000 aura at most: " + max);
        energy.setAura(max);
        Config c = Config.get();

        check(pressure.canActivateSkill(slime, 0), "it can be used");
        pressure.onPressed(slime, 0, 0);
        double spent = 0;
        for (int t = 0; t < 100; t++) {
            if (t % 20 == 0) {
                spent += c.costAfter(t, max);
            }
            check(pressure.onHeld(slime, t, 0), "held on at tick " + t + " with " + energy.getAura() + " aura");
        }
        check(near(energy.getAura(), max - spent), "five seconds cost " + spent + " aura: had " + max + ", has " + energy.getAura());
        check(spent > 5 * c.costAfter(0, max), "and each second cost more than the last");
        check(AuraVisual.showing(slime.getUUID()), "the aura is showing");
        check(near(AuraVisual.radiusOf(slime.getUUID()), c.radiusAfter(96)), "at the size for 5 seconds held: " + AuraVisual.radiusOf(slime.getUUID()));
        double speed = zombie.getAttributeValue(Attributes.MOVEMENT_SPEED);
        check(speed > 0 && speed < zombieSpeed * 0.5, "the zombie is slowed but not stopped: " + speed + " of " + zombieSpeed);

        energy.setAura(max);
        for (int t = 100; t < 170; t++) {
            check(pressure.onHeld(slime, t, 0), "held on at tick " + t);
        }
        check(zombie.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0, "after 8 seconds the zombie cannot move: " + zombie.getAttributeValue(Attributes.MOVEMENT_SPEED));
        check(slime.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0, "the user can");

        // Out of aura: the next second is refused, and no aura is taken that was not there.
        energy.setAura(c.costAfter(180, max) * 0.5);
        for (int t = 170; t < 180; t++) {
            check(pressure.onHeld(slime, t, 0), "still held at tick " + t);
        }
        double left = energy.getAura();
        check(!pressure.onHeld(slime, 180, 0), "it ends when the aura cannot pay for another second");
        check(energy.getAura() == left, "and takes none of what little aura was left: " + energy.getAura() + " of " + left);
        check(!AuraVisual.showing(slime.getUUID()), "running dry takes the aura away");
        check(pressure.onCoolDown(0), "and starts the wait before the next use");
        int wait = pressure.getCoolDown(0);
        pressure.onRelease(slime, 180, 0, 0);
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
