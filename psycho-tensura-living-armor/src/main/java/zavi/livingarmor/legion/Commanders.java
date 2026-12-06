package zavi.livingarmor.legion;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import zavi.livingarmor.Config;
import zavi.livingarmor.LivingArmor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Legion Commander: an elite construct that leads the few of its
 * owner's constructs nearest to it. Those it leads hear their owner's
 * orders wherever the Commander hears them, take up the foes one another
 * and the Commander are fighting, and keep step a little faster. It adds
 * no command and raises nothing: it only makes a small group work as one.
 */
public final class Commanders {
    private static final ResourceLocation SPEED = LivingArmor.id("commander_speed");
    /** Which Commander each led construct follows, by construct id. Worked out again every second. */
    private static final Map<UUID, UUID> LED = new HashMap<>();

    private Commanders() {}

    /** The Commander that leads this construct, if one does and is still there. */
    public static ConstructEntity leader(UUID construct) {
        UUID id = LED.get(construct);
        return id == null ? null : Legion.body(id);
    }

    /** Do these two work as one group: one leads the other, or the same Commander leads both? */
    public static boolean together(ConstructEntity a, ConstructEntity b) {
        if (a.record == null || b.record == null) {
            return false;
        }
        UUID la = LED.get(a.record.id), lb = LED.get(b.record.id);
        return la != null && (la.equals(lb) || la.equals(b.record.id)) || lb != null && lb.equals(a.record.id);
    }

    /** Once a second for one owner: who leads whom. */
    public static void second(LivingEntity owner, List<Construct> mine) {
        Config.Commander n = Config.get().commander;
        List<ConstructEntity> commanders = new ArrayList<>(), others = new ArrayList<>();
        for (Construct c : mine) {
            LED.remove(c.id);
            ConstructEntity body = c.life == Construct.Life.ACTIVE ? Legion.body(c.id) : null;
            if (body == null || !body.isAlive()) {
                continue;
            }
            (c.role == Construct.Role.COMMANDER ? commanders : others).add(body);
        }
        for (ConstructEntity commander : commanders) {
            List<ConstructEntity> near = new ArrayList<>();
            for (ConstructEntity other : others) {
                if (!LED.containsKey(other.record.id) && other.level() == commander.level() && other.distanceToSqr(commander) <= n.reach * n.reach) {
                    near.add(other);
                }
            }
            near.sort(Comparator.comparingDouble(other -> other.distanceToSqr(commander)));
            for (int i = 0; i < near.size() && i < n.leads; i++) {
                LED.put(near.get(i).record.id, commander.record.id);
            }
        }
        for (ConstructEntity other : others) {
            pace(other, LED.containsKey(other.record.id) ? n.speedPercent / 100.0 : 0);
        }
        for (ConstructEntity commander : commanders) {
            pace(commander, 0);
        }
    }

    private static void pace(ConstructEntity body, double more) {
        AttributeInstance speed = body.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        AttributeModifier has = speed.getModifier(SPEED);
        if (more <= 0) {
            if (has != null) {
                speed.removeModifier(SPEED);
            }
        } else if (has == null || Math.abs(has.amount() - more) > 1.0e-6) {
            speed.removeModifier(SPEED);
            speed.addTransientModifier(new AttributeModifier(SPEED, more, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    static void forget() {
        LED.clear();
    }
}
