package zavi.livingarmor.race;

import io.github.manasmods.manascore.race.api.ManasRaceInstance;
import io.github.manasmods.tensura.race.template.EvolutionRequirement;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.T;

/**
 * What a Living Armor has done, counted for its evolutions and skills.
 * The numbers live in the race's own memory on the player, which Tensura
 * keeps through evolutions and sends to that player's game, so the
 * evolution screen can show them.
 */
public final class Deeds {
    /** Damage it dealt with its own hands. */
    public static final String FOUGHT = "fought";
    /** Damage it took in a wearer's place. */
    public static final String INTERCEPTED = "intercepted";
    /** Times it kept somebody alive: a blow taken for a wearer who was low, or a construct of its saving an ally. Counted as damage taken for others while they were under half health. */
    public static final String PROTECTED = "protected";
    /** Orders given to constructs that were then carried out (a target felled, a post held), counted as constructs' kills under orders plus constructs raised. */
    public static final String COMMANDED = "commanded";
    /** Foes with at least a third of its own EP that it or its constructs felled. */
    public static final String STRONG_KILLS = "strongKills";
    /** Everything its constructs have felled. */
    public static final String CONSTRUCT_KILLS = "constructKills";
    /** Enchanted armor pieces given up in the ritual. */
    public static final String RITUAL = "ritual";
    /** Constructs of its that have reached veteran standing. */
    public static final String VETERANS = "veterans";
    /** Repairs and new pieces done for its constructs, and field repairs. */
    public static final String FORGED = "forged";
    /** Seconds spent worn. */
    public static final String WORN = "wornSeconds";

    private Deeds() {}

    public static double of(LivingEntity entity, String deed) {
        return T.memory(entity).getDouble(deed);
    }

    public static void add(LivingEntity entity, String deed, double amount) {
        if (amount <= 0 || !T.isArmor(entity)) {
            return;
        }
        CompoundTag memory = T.memory(entity);
        memory.putDouble(deed, memory.getDouble(deed) + amount);
        T.remembered(entity);
    }

    public static void set(LivingEntity entity, String deed, double amount) {
        if (!T.isArmor(entity)) {
            return;
        }
        T.memory(entity).putDouble(deed, amount);
        T.remembered(entity);
    }

    /** "Have done this much of that", as one line of an evolution's demands. */
    public static final class Need extends EvolutionRequirement {
        private final String deed, words;
        private final double much;

        public Need(String deed, double much, String words) {
            this.deed = deed;
            this.much = much;
            this.words = words;
        }

        @Override
        public float getProgress(ManasRaceInstance instance, LivingEntity entity) {
            if (much <= 0) {
                return 1f;
            }
            double done = instance.getTag() == null ? 0 : instance.getTag().getDouble(deed);
            return (float) Math.min(1.0, done / much);
        }

        @Override
        public Component getRequirementComponent(ManasRaceInstance instance, LivingEntity entity) {
            double done = instance.getTag() == null ? 0 : instance.getTag().getDouble(deed);
            return Component.translatable("psycho_living_armor.evolution." + words, (long) Math.min(done, much), (long) Math.ceil(much));
        }
    }
}
