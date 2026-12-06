package zavi.livingarmor.legion;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Stage;
import zavi.livingarmor.link.Links;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Where each construct of a legion should stand when it has nobody to
 * fight. A formation gives every following construct a spot about its
 * owner (or about where the owner stood when it was called, for the
 * circle); the construct walks there in place of trailing behind.
 *
 * Spots are put on ground that can be stood on, a spot that cannot be
 * reached is given up for a while (see ConstructEntity), and a construct
 * with a foe leaves its spot to fight, though a line or a wall keeps it
 * from chasing far. Constructs held in reserve stand well behind in any
 * formation, and take up no foe until ordered forward.
 */
public final class Formations {
    private Formations() {}

    /** In the order they are unlocked. */
    public enum Kind {
        NONE(Stage.LIVING, 0), ESCORT(Stage.ENCHANTED, 0), CIRCLE(Stage.ENCHANTED, 8), SKIRMISH(Stage.ENCHANTED, 0),
        SHIELD_WALL(Stage.DREAD, 6), WEDGE(Stage.DREAD, 0), BATTLE_LINE(Stage.DREAD, 10);

        public final Stage from;
        /** How far from its spot a construct in this formation will chase; 0 for as far as ever. */
        public final double leash;

        Kind(Stage from, double leash) {
            this.from = from;
            this.leash = leash;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static Kind of(String name) {
        for (Kind kind : Kind.values()) {
            if (kind.id().equals(name)) {
                return kind;
            }
        }
        return Kind.NONE;
    }

    /** A formation's number from its name, 0 for none. */
    public static int number(String name) {
        return of(name).ordinal();
    }

    /** How many formations a stage has unlocked. */
    public static int unlocked(Stage stage) {
        int count = 0;
        for (Kind kind : Kind.values()) {
            if (kind != Kind.NONE && stage.atLeast(kind.from)) {
                count++;
            }
        }
        return count;
    }

    /** The owner picks a formation by its number (-1: the next one); false if their stage has not unlocked it. */
    static boolean choose(LivingEntity owner, Stage stage, int number) {
        LegionState state = Legion.state(owner.getServer());
        int most = unlocked(stage);
        if (number < 0) {
            number = (number(state.formation(owner.getUUID())) + 1) % (most + 1);
        }
        if (number > most || number >= Kind.values().length) {
            return false;
        }
        state.formation(owner.getUUID(), Kind.values()[number].id());
        state.formationAt(owner.getUUID(), owner.blockPosition());
        state.setDirty();
        return true;
    }

    /** Ground that can be stood on at or near this spot (up to three blocks up or down); null if there is none. */
    public static Vec3 ground(Level level, Vec3 spot, double about) {
        BlockPos at = BlockPos.containing(spot.x, about + 0.01, spot.z);
        if (!level.isLoaded(at)) {
            return null;
        }
        for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3}) {
            BlockPos p = at.above(dy);
            if (level.getBlockState(p.below()).blocksMotion() && !level.getBlockState(p).blocksMotion() && !level.getBlockState(p.above()).blocksMotion()
                    && level.getFluidState(p).isEmpty()) {
                return new Vec3(spot.x, p.getY(), spot.z);
            }
        }
        return null;
    }

    /** 0 for those who go in front, 1 for the middle, 2 for those who fight from behind. */
    private static int rank(ConstructEntity body) {
        Construct c = body.record;
        if (body.getMainHandItem().getItem() instanceof ProjectileWeaponItem || c.role == Construct.Role.MARKSMAN || c.role == Construct.Role.SPELLBOUND) {
            return 2;
        }
        return c.role == Construct.Role.GUARDIAN || c.role == Construct.Role.VANGUARD ? 0 : 1;
    }

    /** The spots of a formation for this many, as steps to the right and forward of its middle; the first are the front. */
    public static List<double[]> spots(Kind kind, int count, int front, int back) {
        List<double[]> spots = new ArrayList<>();
        switch (kind) {
            case ESCORT, CIRCLE, SKIRMISH -> {
                double radius = kind == Kind.ESCORT ? 2.5 : kind == Kind.CIRCLE ? 5 : 6;
                for (int i = 0; i < count; i++) {
                    // the first stands straight ahead, the rest fill the ring to either side in turn
                    int step = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1);
                    double angle = Math.PI * 2 * step / count, far = kind == Kind.SKIRMISH ? radius + (i % 3) * 2.5 : Math.max(radius, count * 0.45);
                    spots.add(new double[]{Math.sin(angle) * far, Math.cos(angle) * far});
                }
            }
            case SHIELD_WALL -> {
                // those who go in front shoulder to shoulder ahead; everyone else in a second rank behind the owner
                int wall = front > 0 ? front : count - back;
                line(spots, wall, 3, 1.25);
                line(spots, count - wall, -2, 1.5);
            }
            case WEDGE -> {
                for (int i = 0; i < count; i++) {
                    int row = (i + 1) / 2;
                    spots.add(new double[]{(i % 2 == 0 ? 1 : -1) * row * 1.5, 4 - row * 1.5});
                }
            }
            case BATTLE_LINE -> {
                line(spots, count - back, 3.5, 1.75);
                line(spots, back, -2.5, 2);
            }
            default -> {
            }
        }
        return spots;
    }

    private static void line(List<double[]> spots, int count, double forward, double apart) {
        for (int i = 0; i < count; i++) {
            spots.add(new double[]{(i - (count - 1) / 2.0) * apart, forward});
        }
    }

    static void second(LivingEntity owner, List<Construct> mine, Stage stage) {
        LegionState state = Legion.state(owner.getServer());
        Kind kind = of(state.formation(owner.getUUID()));
        if (!stage.atLeast(kind.from)) {
            kind = Kind.NONE;
        }
        long now = owner.level().getGameTime();
        List<ConstructEntity> placed = new ArrayList<>(), reserve = new ArrayList<>();
        for (Construct c : mine) {
            ConstructEntity body = c.life == Construct.Life.ACTIVE ? Legion.body(c.id) : null;
            if (body == null) {
                continue;
            }
            boolean follows = c.move == Construct.Move.FOLLOW && body.level() == owner.level() && now >= body.noFormationUntil;
            if (follows && c.held) {
                reserve.add(body);
            } else if (follows && kind != Kind.NONE) {
                placed.add(body);
            } else {
                body.formed = null;
                body.formedLeash = 0;
            }
        }
        if (placed.isEmpty() && reserve.isEmpty()) {
            return;
        }
        // the formation faces as its owner does; a worn owner, as its wearer does
        LivingEntity wearer = Links.wearerOf(owner.getUUID());
        LivingEntity lead = wearer != null ? wearer : owner;
        Vec3 middle = lead.position();
        if (kind == Kind.CIRCLE && state.formationAt(owner.getUUID()) != null) {
            middle = Vec3.atBottomCenterOf(state.formationAt(owner.getUUID()));
        }
        Vec3 forward = Vec3.directionFromRotation(0, lead.getYRot()), right = new Vec3(-forward.z, 0, forward.x);
        if (kind == Kind.WEDGE) {
            // a wedge points at the foe, if anyone has one
            for (ConstructEntity body : placed) {
                if (body.getTarget() != null && body.getTarget().isAlive()) {
                    Vec3 to = body.getTarget().position().subtract(middle).multiply(1, 0, 1);
                    if (to.lengthSqr() > 1) {
                        forward = to.normalize();
                        right = new Vec3(-forward.z, 0, forward.x);
                    }
                    break;
                }
            }
        }
        placed.sort(Comparator.<ConstructEntity>comparingInt(Formations::rank).thenComparingLong(b -> b.record.born).thenComparing(b -> b.record.id));
        int front = 0, back = 0;
        for (ConstructEntity body : placed) {
            int rank = rank(body);
            front += rank == 0 ? 1 : 0;
            back += rank == 2 ? 1 : 0;
        }
        List<double[]> spots = spots(kind, placed.size(), front, back);
        for (int i = 0; i < placed.size(); i++) {
            ConstructEntity body = placed.get(i);
            double[] spot = spots.get(i);
            body.formed = ground(owner.level(), middle.add(right.scale(spot[0])).add(forward.scale(spot[1])), middle.y);
            body.formedLeash = kind.leash;
        }
        for (int i = 0; i < reserve.size(); i++) {
            ConstructEntity body = reserve.get(i);
            body.formed = ground(owner.level(), lead.position().add(right.scale((i - (reserve.size() - 1) / 2.0) * 1.5)).add(forward.scale(-7)), lead.getY());
            body.formedLeash = 0;
        }
    }
}
