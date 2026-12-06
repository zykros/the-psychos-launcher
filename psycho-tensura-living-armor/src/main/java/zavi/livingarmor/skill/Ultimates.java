package zavi.livingarmor.skill;

import dev.architectury.registry.registries.RegistrySupplier;
import io.github.manasmods.manascore.network.api.util.Changeable;
import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.tensura.ability.SkillHelper;
import io.github.manasmods.tensura.ability.TensuraSkillInstance;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.link.Link;
import zavi.livingarmor.link.Links;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The two Ultimate Skills, and the one choice between them.
 *
 * Tensura (2.0.1.3) has the Ultimate kind of skill but no Ultimate Skill
 * of its own and no way for a Unique Skill to become one, so the way is
 * this mod's: a Living Armor that has awakened (by Tensura's own rules,
 * untouched) and has mastered Armorer may choose Hephaestus or Aegis.
 * The choice is made once and cannot be taken back. Armorer is kept: its
 * three arts stay in use.
 *
 * What each does that is always at work is in Powers; what is used by
 * hand (Shared Perception; Absolute Guard and Spiritual Sanctuary) and
 * Guardian Intervention are here.
 */
public final class Ultimates {
    public static final String HEPHAESTUS = "hephaestus", AEGIS = "aegis";
    static final Map<String, RegistrySupplier<UltimateSkill>> BY_KEY = new HashMap<>();
    private static final String INTERVENED = "intervenedAt", TOLD = "ascendTold";

    /** An Absolute Guard on somebody: who raised it and until when. */
    private record Guard(UUID owner, long until) {}

    /** A Spiritual Sanctuary. */
    private static final class Field {
        final UUID owner;
        final ServerLevel level;
        final Vec3 middle;
        final long until;

        Field(UUID owner, ServerLevel level, Vec3 middle, long until) {
            this.owner = owner;
            this.level = level;
            this.middle = middle;
            this.until = until;
        }
    }

    private static final Map<UUID, Guard> GUARDS = new HashMap<>();
    private static final List<Field> FIELDS = new ArrayList<>();

    private Ultimates() {}

    /** Does this Living Armor have this Ultimate Skill, and may it use it? */
    public static boolean has(LivingEntity entity, String key) {
        RegistrySupplier<UltimateSkill> skill = BY_KEY.get(key);
        if (skill == null || entity == null || !T.isArmor(entity)) {
            return false;
        }
        return SkillAPI.getSkillsFrom(entity).getSkill(skill.get()).filter(instance -> instance.getMastery() >= 0).isPresent();
    }

    /** Which one it has chosen, or null. */
    public static String chosen(LivingEntity entity) {
        for (String key : List.of(HEPHAESTUS, AEGIS)) {
            RegistrySupplier<UltimateSkill> skill = BY_KEY.get(key);
            if (skill != null && SkillAPI.getSkillsFrom(entity).getSkill(skill.get()).isPresent()) {
                return key;
            }
        }
        return null;
    }

    /** Why this creature may not choose an Ultimate Skill now; null if it may. */
    public static String cannotAscend(LivingEntity entity) {
        Stage stage = T.stage(entity);
        if (stage == null) {
            return "not_armor";
        }
        if (chosen(entity) != null) {
            return "chosen";
        }
        if (!stage.awakened()) {
            return "not_awakened";
        }
        ManasSkillInstance armorer = ArmorSkills.armorer(entity).orElse(null);
        if (armorer == null) {
            return "no_armorer";
        }
        return armorer.isMastered(entity) ? null : "not_mastered";
    }

    /** The choice. Null when made, else why not. */
    public static String choose(LivingEntity entity, String which) {
        RegistrySupplier<UltimateSkill> skill = BY_KEY.get(which);
        if (skill == null) {
            return "nothing";
        }
        String why = cannotAscend(entity);
        if (why != null) {
            return why;
        }
        TensuraSkillInstance instance = new TensuraSkillInstance(skill.get());
        instance.getOrCreateTag().putBoolean("NoMagiculeCost", true);   // it has been paid for in mastery
        if (!SkillHelper.learnSkill(entity, instance)) {
            return "nothing";
        }
        if (entity instanceof ServerPlayer player) {
            player.sendSystemMessage(Component.translatable("psycho_living_armor.ascend.done", Component.translatable("psycho_living_armor.skill." + which)).withStyle(ChatFormatting.GOLD));
            player.playNotifySound(zavi.livingarmor.Sounds.of("ascend"), SoundSource.PLAYERS, 1f, 1f);
        }
        return null;
    }

    /** Tells a player once that the choice is open to them. */
    static void notice(ServerPlayer player) {
        if (cannotAscend(player) != null) {
            return;
        }
        CompoundTag memory = T.memory(player);
        if (memory.getBoolean(TOLD)) {
            return;
        }
        memory.putBoolean(TOLD, true);
        T.remembered(player);
        player.sendSystemMessage(Component.translatable("psycho_living_armor.ascend.open").withStyle(ChatFormatting.GOLD));
    }

    // ---- who a field or a guard is for ----

    /** Is this creature on the owner's side: the owner, whoever wears them or theirs, their constructs, and their allies as the game and Tensura count them. */
    public static boolean friend(UUID owner, LivingEntity ownerHere, LivingEntity who) {
        if (who.getUUID().equals(owner)) {
            return true;
        }
        if (who instanceof ConstructEntity body) {
            return owner.equals(body.getOwnerUUID());
        }
        if (Links.wears(owner, who)) {
            return true;
        }
        return ownerHere != null && who != ownerHere && who.isAlliedTo(ownerHere);
    }

    // ---- Hephaestus: Shared Perception ----

    /** Outlines what the owner's constructs fight and what threatens them, and tells the owner of each. False if there is nothing to tell or it cannot be paid. */
    public static boolean perceive(LivingEntity owner) {
        Config.Ultimate n = Config.get().ultimate;
        MinecraftServer server = owner.getServer();
        Stage stage = T.stage(owner);
        if (server == null || stage == null) {
            return false;
        }
        List<MutableComponent> lines = new ArrayList<>();
        Set<LivingEntity> seen = new LinkedHashSet<>();
        for (Construct c : Legion.state(server).of(owner.getUUID())) {
            ConstructEntity body = c.life == Construct.Life.ACTIVE ? Legion.body(c.id) : null;
            if (body == null) {
                continue;
            }
            LivingEntity target = body.getTarget();
            if (target != null && target.isAlive()) {
                seen.add(target);
            }
            int near = 0;
            for (Mob mob : body.level().getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(n.perceptionNear),
                    m -> m.isAlive() && !(m instanceof ConstructEntity) && (m instanceof Monster || m.getTarget() != null && friend(owner.getUUID(), owner, m.getTarget())))) {
                seen.add(mob);
                near++;
            }
            int health = Math.round(100f * body.getHealth() / Math.max(1f, body.getMaxHealth()));
            lines.add(Component.translatable("psycho_living_armor.perception.line", Legion.name(c), health,
                    body.level() == owner.level() ? Math.round(body.distanceTo(owner)) : -1, near,
                    target == null ? Component.translatable("psycho_living_armor.perception.none") : target.getDisplayName()));
        }
        if (lines.isEmpty()) {
            say(owner, "perception.nobody");
            return false;
        }
        if (!T.pay(owner, T.share(owner, n.perceptionCostPercent))) {
            say(owner, "no_magicules");
            return false;
        }
        for (LivingEntity one : seen) {
            one.addEffect(new MobEffectInstance(MobEffects.GLOWING, (int) (n.perceptionSeconds * 20), 0, true, false, false));
        }
        if (owner instanceof ServerPlayer player) {
            player.sendSystemMessage(Component.translatable("psycho_living_armor.perception.title", seen.size()).withStyle(ChatFormatting.AQUA));
            for (MutableComponent line : lines) {
                player.sendSystemMessage(Component.literal(" ").append(line).withStyle(ChatFormatting.GRAY));
            }
            player.playNotifySound(zavi.livingarmor.Sounds.of("perception"), SoundSource.PLAYERS, 1f, 1f);
        }
        return true;
    }

    // ---- Aegis: Absolute Guard ----

    /** Raises the guard over the armor's wearer, or over the armor itself when nobody wears it. */
    public static boolean guard(LivingEntity owner) {
        Config.Ultimate n = Config.get().ultimate;
        LivingEntity wearer = Links.wearerOf(owner.getUUID());
        LivingEntity guarded = wearer != null ? wearer : owner;
        if (!T.pay(owner, T.share(owner, n.guardCostPercent))) {
            say(owner, "no_magicules");
            return false;
        }
        GUARDS.put(guarded.getUUID(), new Guard(owner.getUUID(), guarded.level().getGameTime() + (long) (n.guardSeconds * 20)));
        if (guarded.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD, guarded.getX(), guarded.getY() + 1, guarded.getZ(), 40, 0.5, 0.8, 0.5, 0.05);
            level.playSound(null, guarded.blockPosition(), zavi.livingarmor.Sounds.of("absolute_guard"), SoundSource.PLAYERS, 1f, 1f);
        }
        return true;
    }

    public static boolean guarded(LivingEntity entity) {
        Guard guard = GUARDS.get(entity.getUUID());
        return guard != null && entity.level().getGameTime() < guard.until;
    }

    // ---- Aegis: Spiritual Sanctuary ----

    public static boolean sanctuary(LivingEntity owner) {
        Config.Ultimate n = Config.get().ultimate;
        LivingEntity wearer = Links.wearerOf(owner.getUUID());
        LivingEntity at = wearer != null ? wearer : owner;
        if (!(at.level() instanceof ServerLevel level)) {
            return false;
        }
        if (!T.pay(owner, T.share(owner, n.sanctuaryCostPercent))) {
            say(owner, "no_magicules");
            return false;
        }
        FIELDS.removeIf(field -> field.owner.equals(owner.getUUID()));
        FIELDS.add(new Field(owner.getUUID(), level, at.position(), level.getGameTime() + (long) (n.sanctuarySeconds * 20)));
        level.playSound(null, at.blockPosition(), zavi.livingarmor.Sounds.of("sanctuary"), SoundSource.PLAYERS, 1f, 1f);
        ring(level, at.position(), n.sanctuaryRadius, true);
        return true;
    }

    /** Is this creature inside a sanctuary raised for its side? */
    public static boolean sheltered(LivingEntity entity) {
        if (FIELDS.isEmpty()) {
            return false;
        }
        double radius = Config.get().ultimate.sanctuaryRadius;
        for (Field field : FIELDS) {
            if (field.level == entity.level() && entity.position().distanceToSqr(field.middle) <= radius * radius
                    && friend(field.owner, Legion.owner(field.level.getServer(), field.owner), entity)) {
                return true;
            }
        }
        return false;
    }

    static void ring(ServerLevel level, Vec3 middle, double radius, boolean bright) {
        int points = (int) Math.max(24, radius * 5);
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 * i / points;
            double x = middle.x + Math.cos(angle) * radius, z = middle.z + Math.sin(angle) * radius;
            level.sendParticles(bright ? ParticleTypes.END_ROD : ParticleTypes.SOUL_FIRE_FLAME, x, middle.y + 0.3, z, 1, 0, 0.25, 0, 0.005);
        }
    }

    // ---- the blow ----

    /** Before anything else is taken off a blow: an Absolute Guard, then a sanctuary. */
    public static void hurt(LivingEntity entity, DamageSource source, Changeable<Float> amount) {
        if (GUARDS.isEmpty() && FIELDS.isEmpty() || amount.get() == null || amount.get() <= 0 || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        Config.Ultimate n = Config.get().ultimate;
        Guard guard = GUARDS.get(entity.getUUID());
        if (guard != null) {
            LivingEntity owner = entity.getUUID().equals(guard.owner) ? entity : Legion.owner(entity.getServer(), guard.owner);
            if (owner == null || entity.level().getGameTime() >= guard.until) {
                GUARDS.remove(entity.getUUID());
            } else {
                double stopped = amount.get() * n.guardStopsPercent / 100.0;
                double each = T.share(owner, n.guardCostPercentPerDamage);
                if (each > 0) {
                    double paid = T.take(owner, stopped * each);
                    if (paid + 1.0e-6 < stopped * each) {
                        // it cannot be held any longer
                        stopped = paid / each;
                        GUARDS.remove(entity.getUUID());
                        entity.level().playSound(null, entity.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1f, 0.7f);
                    }
                }
                amount.set((float) Math.max(0, amount.get() - stopped));
            }
        }
        if (amount.get() > 0 && sheltered(entity)) {
            amount.set((float) (amount.get() * (1 - n.sanctuaryEasesPercent / 100.0)));
        }
    }

    /** Guardian Intervention: may this worn armor take the whole of a blow that would kill its wearer? If so it has paid for it. */
    public static boolean intervene(Link link, float blow) {
        ServerPlayer armor = link.armor;
        if (armor == null || !has(armor, AEGIS)) {
            return false;
        }
        Config.Ultimate n = Config.get().ultimate;
        long now = armor.level().getGameTime();
        CompoundTag memory = T.memory(armor);
        if (memory.contains(INTERVENED) && now - memory.getLong(INTERVENED) < (long) (n.interventionCooldown * 20) && now >= memory.getLong(INTERVENED)) {
            return false;
        }
        if (!T.pay(armor, T.share(armor, n.interventionCostPercent))) {
            return false;
        }
        memory.putLong(INTERVENED, now);
        T.remembered(armor);
        armor.setHealth((float) Math.max(1, armor.getHealth() * (1 - n.interventionHealthPercent / 100.0)));
        LivingEntity wearer = link.wearer;
        if (wearer.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, wearer.getX(), wearer.getY() + 1, wearer.getZ(), 50, 0.4, 0.8, 0.4, 0.3);
            level.playSound(null, wearer.blockPosition(), zavi.livingarmor.Sounds.of("intervention"), SoundSource.PLAYERS, 1f, 1f);
        }
        Component say = Component.translatable("psycho_living_armor.aegis.intervened", armor.getDisplayName()).withStyle(ChatFormatting.GOLD);
        armor.displayClientMessage(say, false);
        if (wearer instanceof ServerPlayer player) {
            player.displayClientMessage(say, false);
        }
        return true;
    }

    // ---- each second ----

    public static void second(MinecraftServer server) {
        Config.Ultimate n = Config.get().ultimate;
        GUARDS.entrySet().removeIf(entry -> {
            ServerPlayer one = server.getPlayerList().getPlayer(entry.getKey());
            long now = one != null ? one.level().getGameTime() : server.overworld().getGameTime();
            return now >= entry.getValue().until;
        });
        for (Iterator<Field> all = FIELDS.iterator(); all.hasNext(); ) {
            Field field = all.next();
            LivingEntity owner = Legion.owner(server, field.owner);
            if (owner == null || !owner.isAlive() || field.level.getGameTime() >= field.until || !has(owner, AEGIS)
                    || !T.pay(owner, T.share(owner, n.sanctuaryCostPercentPerSecond))) {
                all.remove();
                field.level.playSound(null, net.minecraft.core.BlockPos.containing(field.middle), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1f, 0.8f);
                continue;
            }
            ring(field.level, field.middle, n.sanctuaryRadius, true);
            if (n.sanctuaryHealPerSecond > 0) {
                for (LivingEntity inside : field.level.getEntitiesOfClass(LivingEntity.class,
                        new net.minecraft.world.phys.AABB(field.middle, field.middle).inflate(n.sanctuaryRadius), LivingEntity::isAlive)) {
                    if (inside.position().distanceToSqr(field.middle) <= n.sanctuaryRadius * n.sanctuaryRadius && inside.getHealth() < inside.getMaxHealth()
                            && friend(field.owner, owner, inside)) {
                        inside.heal((float) n.sanctuaryHealPerSecond);
                    }
                }
            }
        }
    }

    /** For tests and a stopping server. */
    public static void forget() {
        GUARDS.clear();
        FIELDS.clear();
    }

    static void say(LivingEntity entity, String key) {
        if (entity instanceof Player player) {
            player.displayClientMessage(Component.translatable("psycho_living_armor.ultimate." + key).withStyle(ChatFormatting.RED), true);
        }
    }
}
