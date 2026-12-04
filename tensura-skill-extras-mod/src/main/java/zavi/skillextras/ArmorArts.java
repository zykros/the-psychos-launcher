package zavi.skillextras;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Living Armor's arts: what it does, with a key, from inside its
 * wearer. Six of them, each lighting the armour in its own colour, and
 * three combos made by using one soon after another.
 *
 * <ul>
 * <li>Blood Transfusion (red, held): the armour gives up its own health to heal its wearer.</li>
 * <li>Empower (gold): the wearer's next blow does extra damage. It is the wearer who must land it.</li>
 * <li>Bulwark (blue): for a few seconds the armour takes every hit for its wearer.</li>
 * <li>Aura Burst (violet): everything near the wearer is thrown back, hurt and slowed.</li>
 * <li>Retribution (orange): for a few seconds whoever strikes the wearer takes part of it back.</li>
 * <li>Purge (white): the wearer's harmful effects are taken off, and they are faster for a moment.</li>
 * </ul>
 *
 * Combos: Bulwark then Aura Burst is a Fortress Nova (twice the reach, and
 * what it hits is held still); Retribution then Bulwark is an Iron Maiden
 * (twice as much thrown back while the Bulwark lasts); Empower, landed by
 * the wearer, then Blood Transfusion is a Vampiric Edge (the transfusion
 * costs the armour no health for a few seconds).
 *
 * This is plain Minecraft: the timers live on the wearing (ArmorLink.Link)
 * and are looked at by ArmorLink when a blow lands. Who may use an art, and
 * what it costs in magicules, is the Tensura side's business
 * (ArmorActiveSkill); the numbers come in as arguments.
 */
public final class ArmorArts {
    private static final Map<String, Vector3f> DUST = Map.of(
            "red", new Vector3f(1f, 0.15f, 0.15f), "gold", new Vector3f(1f, 0.8f, 0.2f), "blue", new Vector3f(0.3f, 0.6f, 1f),
            "violet", new Vector3f(0.7f, 0.35f, 1f), "orange", new Vector3f(1f, 0.5f, 0.1f), "white", new Vector3f(0.95f, 0.95f, 1f));
    private static final int VAMPIRIC_TICKS = 80, NOVA_HOLD_TICKS = 40;

    /** What a wearing's arts are doing: mostly "until this server tick". */
    public static final class State {
        String colour;
        int colourUntil;
        int bulwarkUntil, retributionUntil, empowerUntil, speedUntil, vampiricUntil, slowUntil, holdUntil;
        double empowerDamage, retributionShare, speed, slowRadius, slow;
        boolean ironMaiden;
        String last;          // the art used last, for combos
        int lastTick, landedTick = -100000;
        /** The combos this wearing has made, newest last (for tests and the picture client's log). */
        public final List<String> combos = new ArrayList<>();

        public String colour(int now) {
            return now < colourUntil ? colour : null;
        }

        public boolean bulwark(int now) {
            return now < bulwarkUntil;
        }

        public boolean retribution(int now) {
            return now < retributionUntil;
        }

        public boolean empowered(int now) {
            return now < empowerUntil;
        }

        public boolean vampiric(int now) {
            return now < vampiricUntil;
        }

        public boolean ironMaiden(int now) {
            return ironMaiden && bulwark(now);
        }

        double speed(int now) {
            return now < speedUntil ? speed : 0;
        }
    }

    private ArmorArts() {}

    private static int now(ArmorLink.Link link) {
        return link.armor.server.getTickCount();
    }

    private static int window() {
        return (int) (Config.get().armorComboSeconds * 20);
    }

    /** Whether the art used last was this one, soon enough for a combo. */
    private static boolean follows(ArmorLink.Link link, String art, int now) {
        return art.equals(link.arts.last) && now - link.arts.lastTick <= window();
    }

    private static void used(ArmorLink.Link link, String art, int now) {
        link.arts.last = art;
        link.arts.lastTick = now;
    }

    // ---- the six arts ----

    /**
     * One second of Blood Transfusion: the armour loses "give" of its own maximum health and the wearer
     * is healed by "kept" of that. Returns false when the armour has no more health to give (it never
     * gives itself down to breaking) or the wearer needs none.
     */
    public static boolean transfuse(ArmorLink.Link link, double give, double kept) {
        int now = now(link);
        State s = link.arts;
        LivingEntity wearer = link.wearer;
        if (wearer.getHealth() >= wearer.getMaxHealth()) {
            return false;
        }
        if (!s.vampiric(now) && now - s.landedTick <= window()) {
            s.vampiricUntil = now + VAMPIRIC_TICKS;   // Empower, landed, then this
            s.landedTick = -100000;
            combo(link, "vampiric_edge", "red");
        }
        float amount = (float) (link.armor.getMaxHealth() * give);
        if (!s.vampiric(now)) {
            float floor = (float) Math.min(Config.get().armorBreakHealth, link.armor.getMaxHealth());
            if (link.armor.getHealth() - amount <= floor) {
                return false;
            }
            link.armor.setHealth(link.armor.getHealth() - amount);
        }
        wearer.heal((float) (amount * kept));
        light(link, "red", 25);
        burst(link, "red", 10);
        used(link, "transfusion", now);
        return true;
    }

    /** Empower: the wearer's next blow within so many ticks does this much more damage. */
    public static void empower(ArmorLink.Link link, double damage, int ticks) {
        int now = now(link);
        link.arts.empowerDamage = damage;
        link.arts.empowerUntil = now + ticks;
        light(link, "gold", ticks);
        burst(link, "gold", 16);
        used(link, "empower", now);
    }

    /** Bulwark: for so many ticks the armour takes every hit for its wearer. After a Retribution it is an Iron Maiden. */
    public static void bulwark(ArmorLink.Link link, int ticks) {
        int now = now(link);
        State s = link.arts;
        s.ironMaiden = follows(link, "retribution", now) && s.retribution(now);
        s.bulwarkUntil = now + ticks;
        if (s.ironMaiden) {
            s.retributionUntil = Math.max(s.retributionUntil, s.bulwarkUntil);
            combo(link, "iron_maiden", "orange");
        }
        light(link, "blue", ticks);
        burst(link, "blue", 20);
        used(link, "bulwark", now);
    }

    /**
     * Aura Burst: everything alive within reach of the wearer, but the wearer's own side, is thrown back,
     * hurt and slowed for so many ticks. During a Bulwark it is a Fortress Nova: twice the reach, and
     * what it hits is held still for a moment. Returns those it hit.
     */
    public static List<LivingEntity> auraBurst(ArmorLink.Link link, double radius, double damage, double slow, int slowTicks) {
        int now = now(link);
        State s = link.arts;
        boolean nova = follows(link, "bulwark", now) && s.bulwark(now);
        if (nova) {
            radius *= 2;
            combo(link, "fortress_nova", "blue");
        }
        LivingEntity wearer = link.wearer;
        Vec3 middle = wearer.position();
        List<LivingEntity> hit = new ArrayList<>();
        double reach = radius;
        for (LivingEntity target : wearer.level().getEntitiesOfClass(LivingEntity.class, AABB.ofSize(middle, radius * 2, radius * 2, radius * 2),
                e -> e != wearer && e != link.armor && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand) && !e.isAlliedTo(wearer))) {
            if (target.distanceToSqr(middle) > reach * reach) {
                continue;
            }
            hit.add(target);
            if (damage > 0) {
                target.hurt(wearer instanceof ServerPlayer p ? wearer.damageSources().playerAttack(p) : wearer.damageSources().mobAttack(wearer), (float) damage);
            }
            Vec3 away = target.position().subtract(middle);
            double far = Math.max(0.3, away.horizontalDistance());
            target.knockback(nova ? 1.6 : 1.1, -away.x / far, -away.z / far);
            target.hurtMarked = true;
        }
        s.slowRadius = radius;
        s.slow = slow;
        s.slowUntil = now + slowTicks;
        s.holdUntil = nova ? now + NOVA_HOLD_TICKS : 0;
        light(link, "violet", 30);
        ring(link, "violet", radius);
        used(link, "aura_burst", now);
        return hit;
    }

    /** Retribution: for so many ticks whoever strikes the wearer takes this share of the blow back. */
    public static void retribution(ArmorLink.Link link, double share, int ticks) {
        int now = now(link);
        link.arts.retributionShare = share;
        link.arts.retributionUntil = now + ticks;
        light(link, "orange", ticks);
        burst(link, "orange", 16);
        used(link, "retribution", now);
    }

    /** Purge: the wearer's harmful effects are taken off, and for so many ticks they are this much faster. Returns how many were taken off. */
    public static int purge(ArmorLink.Link link, double speed, int ticks) {
        int now = now(link);
        int gone = 0;
        for (MobEffectInstance effect : new ArrayList<>(link.wearer.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL && link.wearer.removeEffect(effect.getEffect())) {
                gone++;
            }
        }
        link.wearer.clearFire();
        link.arts.speed = speed;
        link.arts.speedUntil = now + ticks;
        light(link, "white", ticks);
        burst(link, "white", 24);
        used(link, "purge", now);
        return gone;
    }

    // ---- what ArmorLink asks when a blow lands ----

    /** The wearer has struck something: an Empower that was waiting goes off. */
    static void wearerStruck(ArmorLink.Link link, LivingEntity target, int now) {
        State s = link.arts;
        if (!s.empowered(now) || target == link.wearer || !target.isAlive()) {
            return;
        }
        s.empowerUntil = 0;
        s.landedTick = now;
        LivingEntity wearer = link.wearer;
        target.invulnerableTime = 0;
        target.hurt(wearer instanceof ServerPlayer p ? wearer.damageSources().playerAttack(p) : wearer.damageSources().mobAttack(wearer), (float) s.empowerDamage);
        Vec3 away = target.position().subtract(wearer.position());
        double far = Math.max(0.3, away.horizontalDistance());
        target.knockback(0.9, -away.x / far, -away.z / far);
        target.hurtMarked = true;
        light(link, "gold", 10);
        burstAt(link, target, "gold", 20);
        Sounds.play(wearer, Sounds.EMPOWER_HIT);
    }

    /** The wearer has been struck: a Retribution throws part of it back (twice as much in an Iron Maiden). */
    static void wearerHurt(ArmorLink.Link link, LivingEntity attacker, float taken, int now) {
        State s = link.arts;
        if (!s.retribution(now) || !attacker.isAlive() || attacker == link.armor) {
            return;
        }
        double share = s.retributionShare * (s.ironMaiden(now) ? 2 : 1);
        attacker.invulnerableTime = 0;
        attacker.hurt(link.wearer.damageSources().thorns(link.wearer), (float) (taken * share));
        burstAt(link, attacker, "orange", 8);
    }

    /** Every tick of a wearing: an Aura Burst's slowing goes on for as long as it lasts. */
    static void tick(ArmorLink.Link link, int now) {
        State s = link.arts;
        if (now < s.slowUntil) {
            Pressure.apply(link.wearer, s.slowRadius, now < s.holdUntil ? 1.0 : s.slow, e -> e != link.armor && !e.isAlliedTo(link.wearer));
        }
    }

    // ---- how it looks and sounds ----

    /** Lights the armour in this colour for so many ticks (the newest colour wins). */
    public static void light(ArmorLink.Link link, String colour, int ticks) {
        link.arts.colour = colour;
        link.arts.colourUntil = now(link) + ticks;
    }

    private static void combo(ArmorLink.Link link, String name, String colour) {
        link.arts.combos.add(name);
        Component line = Component.translatable("tensura_skill_extras.armor.combo", Component.translatable("tensura_skill_extras.armor.combo." + name))
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        link.armor.displayClientMessage(line, true);
        if (link.wearer instanceof ServerPlayer wearer) {
            wearer.displayClientMessage(line, true);
        }
        burst(link, colour, 40);
        Sounds.play(link.wearer, Sounds.COMBO);
    }

    /** Dust of the art's colour about the wearer. (Dust only: the pack draws other particles enormous.) */
    private static void burst(ArmorLink.Link link, String colour, int count) {
        burstAt(link, link.wearer, colour, count);
    }

    private static void burstAt(ArmorLink.Link link, LivingEntity at, String colour, int count) {
        if (at.level() instanceof ServerLevel world) {
            world.sendParticles(new DustParticleOptions(DUST.get(colour), 1.3f), at.getX(), at.getY() + at.getBbHeight() * 0.55, at.getZ(),
                    count, at.getBbWidth() * 0.6, at.getBbHeight() * 0.35, at.getBbWidth() * 0.6, 0.02);
        }
    }

    private static void ring(ArmorLink.Link link, String colour, double radius) {
        if (!(link.wearer.level() instanceof ServerLevel world)) {
            return;
        }
        int points = (int) Math.min(96, 16 + radius * 8);
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 * i / points;
            for (double out : new double[] {radius * 0.5, radius}) {
                world.sendParticles(new DustParticleOptions(DUST.get(colour), 1.6f), link.wearer.getX() + Math.cos(angle) * out, link.wearer.getY() + 0.4,
                        link.wearer.getZ() + Math.sin(angle) * out, 1, 0, 0.1, 0, 0);
            }
        }
    }

    /** The sound of an art being used, by its name. */
    public static void sound(ArmorLink.Link link, String art) {
        SoundEvent sound = Sounds.ART.get(art);
        if (sound != null) {
            Sounds.play(link.wearer, sound);
        }
    }

    /** What the wearer's attack counts for: the armour's own, which is what an art's damage is a share of. */
    public static double attackOf(ArmorLink.Link link) {
        return link.armor.getAttributeValue(Attributes.ATTACK_DAMAGE);
    }
}
