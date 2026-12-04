package zavi.skillextras.test;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * The skills against the real Tensura: Reincarnated. These only do anything
 * when Tensura is on the test server (put it and what it needs in
 * build/gametest/mods); without it they pass at once, having tested nothing.
 */
public class TensuraTests implements FabricGameTest {
    private static boolean missing(GameTestHelper ctx) {
        if (FabricLoader.getInstance().isModLoaded("tensura")) {
            return false;
        }
        ctx.succeed();
        return true;
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "tensura")
    public void slimesOnly(GameTestHelper ctx) {
        if (!missing(ctx)) {
            TensuraChecks.slimesOnly(ctx);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "tensura")
    public void regeneration(GameTestHelper ctx) {
        if (!missing(ctx)) {
            TensuraChecks.regeneration(ctx);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "tensura", timeoutTicks = 100)
    public void auraPressure(GameTestHelper ctx) {
        if (!missing(ctx)) {
            TensuraChecks.auraPressure(ctx);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "tensura")
    public void armorRaceAndTree(GameTestHelper ctx) {
        if (!missing(ctx)) {
            TensuraChecks.armorRaceAndTree(ctx);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "tensura")
    public void armorEnergy(GameTestHelper ctx) {
        if (!missing(ctx)) {
            TensuraChecks.armorEnergy(ctx);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "tensura")
    public void armorAbility(GameTestHelper ctx) {
        if (!missing(ctx)) {
            TensuraChecks.armorAbility(ctx);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "tensura")
    public void armorSkillsLearnt(GameTestHelper ctx) {
        if (!missing(ctx)) {
            TensuraChecks.armorSkillsLearnt(ctx);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "tensura")
    public void armorSkillsUsed(GameTestHelper ctx) {
        if (!missing(ctx)) {
            TensuraChecks.armorSkillsUsed(ctx);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "tensura")
    public void armorArtsUsed(GameTestHelper ctx) {
        if (!missing(ctx)) {
            TensuraChecks.armorArtsUsed(ctx);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "tensura")
    public void possessionByEp(GameTestHelper ctx) {
        if (!missing(ctx)) {
            TensuraChecks.possessionByEp(ctx);
        }
    }
}
