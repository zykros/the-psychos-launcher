package zavi.livingarmor.legion;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * An owner's word to their constructs. Where a construct should be
 * (follow, hold, guard, assist, retreat) and whom it may fight
 * (aggressive, defensive, passive) are two separate settings. A
 * construct hears an order only within its owner's command range;
 * putting one away, waking it, naming it and releasing it need no
 * range, being matters between the spirit and its own.
 */
public final class Orders {
    private Orders() {}

    public enum Command {
        FOLLOW, HOLD, GUARD, ASSIST, RETREAT, RECALL, AGGRESSIVE, DEFENSIVE, PASSIVE, FOCUS, CLEAR_FOCUS, RESERVE, FORWARD, REST, WAKE, RELEASE, SQUAD, FORMATION, ROLE,
        ATTACH, DETACH, GIVE_RESERVE, SPELL;

        public static Command of(int number) {
            return number < 0 || number >= values().length ? null : values()[number];
        }
    }

    /** An order reaching a construct is seen: a thin thread of spirit from the owner to it, for a moment. A few specks each, and none for one far off. */
    private static void thread(LivingEntity owner, Construct c) {
        ConstructEntity body = Legion.body(c.id);
        if (body == null || !(owner.level() instanceof net.minecraft.server.level.ServerLevel level) || body.level() != level || body.distanceToSqr(owner) > 40 * 40) {
            return;
        }
        net.minecraft.world.phys.Vec3 from = owner.position().add(0, owner.getBbHeight() * 0.7, 0), to = body.position().add(0, body.getBbHeight() * 0.7, 0);
        int specks = (int) Math.max(3, Math.min(10, from.distanceTo(to) / 1.5));
        for (int i = 1; i <= specks; i++) {
            net.minecraft.world.phys.Vec3 at = from.lerp(to, (double) i / (specks + 1));
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
    }

    /** How an order went: how many it was meant for, how many took it, and a reason if none did. */
    public record Answer(int meant, int obeyed, String why) {
        public Component say(Command command) {
            String key = "psycho_living_armor.order." + command.name().toLowerCase(java.util.Locale.ROOT);
            if (obeyed == 0) {
                return Component.translatable("psycho_living_armor.order.none." + why).withStyle(net.minecraft.ChatFormatting.RED);
            }
            return Component.translatable("psycho_living_armor.order.said", Component.translatable(key), obeyed, meant);
        }
    }

    /**
     * Gives an order. "ids" are the constructs it is meant for (none: all
     * that serve); "target" the entity pointed at, "spot" the block pointed
     * at, either of which an order may need; "number" whatever else it
     * takes (a radius, a squad, a role).
     */
    public static Answer give(LivingEntity owner, List<UUID> ids, Command command, Entity target, BlockPos spot, int number) {
        MinecraftServer server = owner.getServer();
        Stage stage = T.stage(owner);
        if (server == null || command == null) {
            return new Answer(0, 0, "nothing");
        }
        if (stage == null) {
            return new Answer(0, 0, "not_armor");
        }
        LegionState state = Legion.state(server);
        List<Construct> meant = new ArrayList<>();
        if (ids == null || ids.isEmpty()) {
            for (Construct c : state.of(owner.getUUID())) {
                if (c.life != Construct.Life.DORMANT || command == Command.WAKE) {
                    meant.add(c);
                }
            }
        } else {
            for (int i = 0; i < ids.size() && i < 128; i++) {
                Construct c = state.get(ids.get(i));
                // someone else's, or none at all: not theirs to command
                if (c != null && c.owner.equals(owner.getUUID()) && !meant.contains(c)) {
                    meant.add(c);
                }
            }
        }
        if (meant.isEmpty()) {
            return new Answer(0, 0, "nothing");
        }
        if (command == Command.FORMATION) {
            return Formations.choose(owner, stage, number) ? new Answer(meant.size(), meant.size(), "") : new Answer(meant.size(), 0, "locked");
        }
        String why = "range";
        int obeyed = 0;
        long now = owner.level().getGameTime();
        for (Construct c : meant) {
            String refused = one(owner, stage, c, command, target, spot, number, now);
            if (refused == null) {
                obeyed++;
                thread(owner, c);
            } else {
                why = refused;
            }
        }
        if (obeyed > 0) {
            zavi.livingarmor.Sounds.at(owner, command == Command.RECALL ? "recall" : "command", command == Command.RECALL ? 0.9f : 0.45f, 1f);
            state.setDirty();
            for (Construct c : meant) {
                ConstructEntity body = Legion.body(c.id);
                if (body != null) {
                    body.sync();
                }
            }
        }
        return new Answer(meant.size(), obeyed, why);
    }

    /** Whether a construct can hear its owner: its body in the same world and within the stage's command range. */
    public static boolean hears(LivingEntity owner, Stage stage, Construct c) {
        ConstructEntity body = Legion.body(c.id);
        if (body == null || body.level() != owner.level()) {
            return false;
        }
        double range = stage.numbers().commandRange + Bonus.range(owner);
        if (body.distanceToSqr(owner) <= range * range) {
            return true;
        }
        // one that a Legion Commander leads hears whatever its Commander hears
        ConstructEntity leader = Commanders.leader(c.id);
        return leader != null && leader.level() == owner.level() && leader.distanceToSqr(owner) <= range * range;
    }

    /** Null if obeyed, else why not. */
    private static String one(LivingEntity owner, Stage stage, Construct c, Command command, Entity target, BlockPos spot, int number, long now) {
        MinecraftServer server = owner.getServer();
        switch (command) {
            case REST -> {
                return switch (Dormancy.rest(owner, c)) {
                    case OK -> null;
                    case FIGHTING -> "fighting";
                    case NO_ROOM -> "no_room";
                    default -> "nothing";
                };
            }
            case WAKE -> {
                return switch (Dormancy.wake(owner, c)) {
                    case OK -> null;
                    case TOO_MANY -> "too_many";
                    case NO_CAPACITY -> "no_capacity";
                    case NO_MAGICULES -> "no_magicules";
                    default -> "nothing";
                };
            }
            case RELEASE -> {
                release(server, c);
                return null;
            }
            case SQUAD -> {
                c.squad = Math.max(0, Math.min(8, number));
                return null;
            }
            case ROLE -> {
                return Workshop.role(owner, stage, c, number);
            }
            case DETACH -> {
                if (c.life != Construct.Life.ATTACHED) {
                    return "nothing";
                }
                zavi.livingarmor.link.Links.endFor(server, c, zavi.livingarmor.link.Links.End.ORDERED);
                return null;
            }
            case GIVE_RESERVE -> {
                return Workshop.fill(owner, stage, c, number);
            }
            case SPELL -> {
                return Workshop.spell(c, number);
            }
            default -> {
            }
        }
        if (c.life == Construct.Life.DORMANT) {
            return "dormant";
        }
        if (c.life == Construct.Life.ATTACHED) {
            return "attached";
        }
        ConstructEntity body = Legion.body(c.id);
        if (command == Command.RECALL) {
            return recall(owner, stage, c, body);
        }
        if (!hears(owner, stage, c)) {
            return "range";
        }
        switch (command) {
            case FOLLOW -> {
                c.move = Construct.Move.FOLLOW;
                c.ward = null;
                c.anchor = null;
            }
            case HOLD, GUARD -> {
                c.move = command == Command.HOLD ? Construct.Move.HOLD : Construct.Move.GUARD;
                c.anchor = spot != null ? spot : body.blockPosition();
                c.ward = null;
                if (command == Command.GUARD) {
                    c.radius = number <= 0 ? 8 : Math.max(2, Math.min(32, number));
                }
            }
            case ASSIST -> {
                if (!(target instanceof LivingEntity ally) || ally == owner || ally instanceof ConstructEntity || !ally.isAlive() || Targeting.hostile(ally)) {
                    return "no_target";
                }
                c.move = Construct.Move.ASSIST;
                c.ward = ally.getUUID();
                c.anchor = null;
                if (body.getTarget() == ally) {
                    body.setTarget(null);
                }
            }
            case RETREAT -> {
                c.move = Construct.Move.RETREAT;
                c.focus = null;
                c.anchor = null;
                body.setTarget(null);
            }
            case AGGRESSIVE -> c.stance = Construct.Stance.AGGRESSIVE;
            case DEFENSIVE -> c.stance = Construct.Stance.DEFENSIVE;
            case PASSIVE -> {
                c.stance = Construct.Stance.PASSIVE;
                c.focus = null;
                body.setTarget(null);
            }
            case FOCUS -> {
                if (!(target instanceof LivingEntity foe) || !Targeting.may(body, foe, true)) {
                    return "no_target";
                }
                c.focus = foe.getUUID();
                if (c.stance == Construct.Stance.PASSIVE) {
                    c.stance = Construct.Stance.DEFENSIVE;
                }
                if (c.move == Construct.Move.RETREAT) {
                    c.move = Construct.Move.FOLLOW;
                }
                c.held = false;
                body.setTarget(foe);
            }
            case CLEAR_FOCUS -> {
                c.focus = null;
                body.setTarget(null);
            }
            case RESERVE -> {
                c.held = true;
                body.setTarget(null);
            }
            case FORWARD -> c.held = false;
            case ATTACH -> {
                return zavi.livingarmor.link.Links.offer(owner, c, target);
            }
            default -> {
                return "nothing";
            }
        }
        return null;
    }

    /** Emergency Recall, from the Dread Armor on: the construct is at its owner's side at once, for magicules by the distance and its strength. Before that, it is told to come back on foot. */
    private static String recall(LivingEntity owner, Stage stage, Construct c, ConstructEntity body) {
        if (!stage.atLeast(Stage.DREAD)) {
            if (!hears(owner, stage, c)) {
                return "range";
            }
            c.move = Construct.Move.RETREAT;
            c.focus = null;
            c.anchor = null;
            body.setTarget(null);
            return null;
        }
        Config.Legion n = Config.get().legion;
        boolean here = c.dimension.equals(owner.level().dimension());
        double far = here ? Math.sqrt(owner.distanceToSqr(c.x, c.y, c.z)) : n.recallOtherWorldBlocks;
        double cost = Economy.recall(T.maxMagicule(owner), stage.numbers().capacity, Stats.of(c, stage), far);
        if (!T.pay(owner, cost)) {
            return "no_magicules";
        }
        if (body != null) {
            body.store();
            body.withdraw();
        }
        c.move = Construct.Move.FOLLOW;
        c.focus = null;
        c.ward = null;
        c.anchor = null;
        ServerLevel level = (ServerLevel) owner.level();
        Vec3 at = Legion.beside(level, owner.position(), owner.getRandom());
        Legion.embody(level, c, at, stage);
        return null;
    }

    /** Lets a construct go for good. Its equipment is not handed back: bound armor ends with its spirit. */
    public static void release(MinecraftServer server, Construct c) {
        if (c.life == Construct.Life.ATTACHED) {
            zavi.livingarmor.link.Links.endFor(server, c, zavi.livingarmor.link.Links.End.ORDERED);
        }
        ConstructEntity body = Legion.body(c.id);
        if (body != null) {
            for (EquipmentSlot slot : Construct.SLOTS) {
                body.setItemSlot(slot, ItemStack.EMPTY);
            }
            body.record = null;
            body.withdraw();
        }
        Legion.state(server).remove(c.id);
    }

    /** A name the owner gives: at most 32 characters, nothing that is not printable. */
    public static boolean rename(LivingEntity owner, UUID id, String name) {
        Construct c = Legion.state(owner.getServer()).get(id);
        if (c == null || !c.owner.equals(owner.getUUID()) || name == null) {
            return false;
        }
        StringBuilder clean = new StringBuilder();
        name.codePoints().filter(ch -> ch >= 32 && ch != 127 && ch != 167).limit(32).forEach(clean::appendCodePoint);
        c.name = clean.toString().trim();
        ConstructEntity body = Legion.body(c.id);
        if (body != null) {
            body.setCustomName(c.name.isEmpty() ? null : Component.literal(c.name));
        }
        Legion.state(owner.getServer()).setDirty();
        return true;
    }

    public static boolean nameSquad(LivingEntity owner, int squad, String name) {
        if (squad < 1 || squad > 8 || name == null) {
            return false;
        }
        StringBuilder clean = new StringBuilder();
        name.codePoints().filter(ch -> ch >= 32 && ch != 127 && ch != 167).limit(24).forEach(clean::appendCodePoint);
        LegionState state = Legion.state(owner.getServer());
        if (clean.toString().isBlank()) {
            state.squads(owner.getUUID()).remove(squad);
        } else {
            state.squads(owner.getUUID()).put(squad, clean.toString().trim());
        }
        state.setDirty();
        return true;
    }
}
