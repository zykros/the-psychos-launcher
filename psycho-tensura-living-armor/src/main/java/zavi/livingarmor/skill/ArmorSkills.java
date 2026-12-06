package zavi.livingarmor.skill;

import dev.architectury.registry.registries.RegistrySupplier;
import io.github.manasmods.manascore.skill.api.ManasSkill;
import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.manascore.skill.impl.SkillRegistry;
import io.github.manasmods.tensura.ability.SkillHelper;
import io.github.manasmods.tensura.ability.TensuraSkillInstance;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Config;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Bonus;
import zavi.livingarmor.link.Links;
import zavi.livingarmor.race.Deeds;
import zavi.livingarmor.race.Races;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The Living Armor's skills as Tensura knows them: the race's own, which
 * each stage is born with (they are the same deeds the keys and screens
 * do, put where a Tensura player looks for them: the skill screen and
 * the skill slots), and the Unique Skill Armorer, which is earned by
 * working on armor and never by chance.
 */
public final class ArmorSkills {
    public static final String VESSEL = "armor_vessel", POSSESSION = "symbiotic_possession", ANIMATION = "armor_animation", COMMAND = "legion_command",
            RECALL = "emergency_recall", DOMAIN = "sovereigns_domain";
    private static final String[] RACE = {VESSEL, POSSESSION, ANIMATION, COMMAND, RECALL, DOMAIN};
    public static final Map<String, RegistrySupplier<RaceSkill>> BY_KEY = new LinkedHashMap<>();
    public static RegistrySupplier<ArmorerSkill> ARMORER;
    private static boolean broken;

    private ArmorSkills() {}

    public static void init() {
        for (String key : RACE) {
            BY_KEY.put(key, SkillRegistry.SKILLS.register(LivingArmor.id(key), () -> new RaceSkill(key)));
        }
        ARMORER = SkillRegistry.SKILLS.register(LivingArmor.id("armorer"), ArmorerSkill::new);
        for (String key : List.of(Ultimates.HEPHAESTUS, Ultimates.AEGIS)) {
            Ultimates.BY_KEY.put(key, SkillRegistry.SKILLS.register(LivingArmor.id(key), () -> new UltimateSkill(key)));
        }
        Links.lastStand = Ultimates::intervene;
        Races.skills(ArmorSkills::bornWith);
        Bonus.source = new Powers();
    }

    private static List<ManasSkill> bornWith(Stage stage) {
        List<ManasSkill> skills = new ArrayList<>();
        for (String key : RACE) {
            if (key.equals(DOMAIN) ? stage.atLeast(Stage.SOVEREIGN) : !key.equals(RECALL) || stage.atLeast(Stage.DREAD)) {
                skills.add(BY_KEY.get(key).get());
            }
        }
        return skills;
    }

    /** The Armorer skill a creature has, if it has it and may use it. */
    public static Optional<ManasSkillInstance> armorer(LivingEntity entity) {
        if (ARMORER == null || entity == null) {
            return Optional.empty();
        }
        return SkillAPI.getSkillsFrom(entity).getSkill(ARMORER.get()).filter(instance -> instance.getMastery() >= 0);
    }

    /** 0 without Armorer, 1 with it, and the settings' greater share once it is mastered. */
    public static double armorerStrength(LivingEntity entity) {
        Optional<ManasSkillInstance> has = armorer(entity);
        if (has.isEmpty() || !T.isArmor(entity)) {
            return 0;
        }
        return has.get().isMastered(entity) ? Config.get().armorer.masteredTimes : 1;
    }

    public static void tick(MinecraftServer server) {
        if (broken) {
            return;
        }
        try {
            if (server.getTickCount() % 20 == 3) {
                Ultimates.second(server);
                Domain.second(server);
            }
            if (server.getTickCount() % 60 != 7) {
                return;
            }
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                check(player);
                Ultimates.notice(player);
            }
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            LivingArmor.LOG.error("Psycho Tensura Living Armor: the Armorer skill could not be handed out with this version of Tensura.", e);
        }
    }

    /** Whether this Living Armor has done what Armorer asks. */
    public static boolean earned(LivingEntity entity) {
        Stage stage = T.stage(entity);
        Config.Armorer n = Config.get().armorer;
        return stage != null && stage.tier() >= n.needStageTier && Deeds.of(entity, Deeds.FORGED) >= n.needForged && Deeds.of(entity, Deeds.COMMANDED) >= n.needCommanded;
    }

    /** Gives a Living Armor that has earned it the Unique Skill Armorer. Says whether it was learnt just now. */
    public static boolean check(LivingEntity entity) {
        if (!entity.isAlive() || !earned(entity) || SkillAPI.getSkillsFrom(entity).getSkill(ARMORER.get()).isPresent()) {
            return false;
        }
        TensuraSkillInstance instance = new TensuraSkillInstance(ARMORER.get());
        instance.getOrCreateTag().putBoolean("NoMagiculeCost", true);   // it has been paid for in work
        if (!SkillHelper.learnSkill(entity, instance)) {
            return false;
        }
        if (entity instanceof ServerPlayer player) {
            player.sendSystemMessage(Component.translatable("psycho_living_armor.armorer.learnt").withStyle(ChatFormatting.GOLD));
        }
        return true;
    }

    /** The living thing a creature is looking at within reach, with nothing solid in between; null for none. A worn armor looks with its wearer's eyes, and past its wearer. */
    public static LivingEntity lookedAt(LivingEntity who, double reach, Predicate<LivingEntity> wanted) {
        Vec3 from = who.getEyePosition(), to = from.add(who.getLookAngle().scale(reach));
        HitResult wall = who.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who));
        if (wall.getType() != HitResult.Type.MISS) {
            to = wall.getLocation();
        }
        LivingEntity wearer = Links.wearerOf(who.getUUID());
        Predicate<Entity> ok = e -> e instanceof LivingEntity living && living.isAlive() && !e.isSpectator() && e != wearer && wanted.test(living);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(who.level(), who, from, to, new AABB(from, to).inflate(1), ok, 0.3f);
        return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
    }

    /** May a worn armor (a spectator, to the game) use this skill from inside its wearer? Its own always; others by the settings. */
    public static boolean usableWorn(LivingEntity entity, ManasSkill skill) {
        if (!T.isArmor(entity)) {
            return false;
        }
        if (!entity.level().isClientSide && Links.ofArmor(entity.getUUID()) == null) {
            return false;
        }
        net.minecraft.resources.ResourceLocation id = skill.getRegistryName();
        if (id == null) {
            return false;
        }
        if (id.getNamespace().equals(LivingArmor.MOD_ID)) {
            return true;
        }
        Config.Worn n = Config.get().worn;
        if (n.skillsNeverWhileWorn.contains(id.toString())) {
            return false;
        }
        if (n.skillsWhileWorn.contains(id.toString())) {
            return true;
        }
        return skill instanceof io.github.manasmods.tensura.ability.skill.Skill kind && n.skillTypesWhileWorn.contains(kind.getType().getSerializedName());
    }
}
