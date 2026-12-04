package zavi.skillextras.tensura.armor;

import io.github.manasmods.manascore.race.api.ManasRaceInstance;
import io.github.manasmods.manascore.race.api.RaceAPI;
import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.tensura.registry.attribute.TensuraAttributes;
import io.github.manasmods.tensura.storage.TensuraStorages;
import io.github.manasmods.tensura.storage.ep.IExistence;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import zavi.skillextras.ArmorLink;
import zavi.skillextras.Config;
import zavi.skillextras.SkillExtras;

import java.util.List;
import java.util.Optional;

/**
 * What wearing costs and shares, once a second for every armour that is
 * being worn:
 *
 * - the armour pays magicules for being worn and for each support skill
 *   it has switched on, each a share of its own maximum. When it cannot, its wearer pays instead, three
 *   times over; when neither can, the skills switch off, and if even the
 *   wearing cannot be paid for the armour falls off;
 * - the switched-on skills do their good to the wearer (see ArmorSkills);
 * - the two share their aura: both pools are put together and dealt back
 *   out by the size of each one's own, so both are as full as each other
 *   (never past either's maximum, which Tensura punishes);
 * - a form with a price in the wearer's aura takes it from that shared pool;
 * - the armour's time worn and times worn are counted, for its evolutions
 *   and its skills;
 * - a worn armour's own magicule regeneration is stopped (see rest), and an
 *   unworn one gets a share of its maximum back every second (see recover);
 * - the health it has lost to its wearer's blows is counted, for one of its arts.
 *
 * Magicules are taken by setting the number, never with Tensura's
 * drainEnergy, which kills whoever it empties, and nobody is taken down
 * to nothing, which Tensura answers by putting them to sleep.
 */
public final class ArmorEnergy {
    public static final ResourceLocation WORN = SkillExtras.id("worn");
    private static boolean broken;

    private ArmorEnergy() {}

    public static void tick(MinecraftServer server) {
        if (broken || server.getTickCount() % 20 != 0) {
            return;
        }
        try {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                boolean worn = ArmorLink.worn(player.getUUID()) && !ArmorLink.linkOfArmor(player.getUUID()).free;
                rest(player, worn);
                if (!worn) {
                    recover(player);
                }
            }
            for (ArmorLink.Link link : ArmorLink.links()) {
                if (link.free) {
                    continue;
                }
                second(link);
            }
        } catch (Throwable e) {
            broken = true;
            SkillExtras.LOG.error("The Living Armor's energy does not work with this version of Tensura; wearing costs and shares nothing.", e);
        }
    }

    /**
     * A worn armour gets no magicules back by itself: the world gives everyone about 10 a second, which
     * would otherwise pay for the wearing. Put on and taken off once a second, for every player, so it
     * cannot outlast the wearing.
     */
    static void rest(ServerPlayer player, boolean worn) {
        AttributeInstance regeneration = player.getAttribute(TensuraAttributes.MAGICULE_REGENERATION_MULTIPLIER);
        if (regeneration == null) {
            return;
        }
        boolean has = regeneration.getModifier(WORN) != null;
        if (worn && !has) {
            regeneration.addTransientModifier(new AttributeModifier(WORN, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else if (!worn && has) {
            regeneration.removeModifier(WORN);
        }
    }

    /** This percentage of the creature's maximum magicules. */
    public static double share(LivingEntity entity, double percent) {
        return EnergyHelper.getMaxMagicule(entity) * percent / 100.0;
    }

    /**
     * Takes this many magicules for something the armour does: from the armour if it has them, else from
     * its wearer, so many times over. False if neither could pay (and then nothing was taken).
     */
    public static boolean charge(ArmorLink.Link link, double cost) {
        IExistence mine = TensuraStorages.getExistenceFrom(link.armor), theirs = TensuraStorages.getExistenceFrom(link.wearer);
        Boolean wearerPaid = pay(mine, theirs, cost, Config.get().armorWearerPaysTimes);
        if (wearerPaid == null) {
            return false;
        }
        mine.markDirty();
        theirs.markDirty();
        return true;
    }

    /**
     * An armour that is not being worn gets a share of its maximum magicules back every second. Wearing
     * costs a share of the maximum too, and what the world gives back by itself is a fixed trickle,
     * which would leave a strong armour empty for hours after one wearing.
     */
    public static void recover(ServerPlayer player) {
        double percent = Config.get().armorRestPercent;
        if (percent <= 0 || !player.isAlive() || armorRace(player).isEmpty()) {
            return;
        }
        IExistence mine = TensuraStorages.getExistenceFrom(player);
        double max = EnergyHelper.getMaxMagicule(player);
        if (mine.getMagicule() < max) {
            mine.setMagicule(Math.min(max, mine.getMagicule() + max * percent / 100.0));
            mine.markDirty();
        }
    }

    static double magicule(LivingEntity entity) {
        return TensuraStorages.getExistenceFrom(entity).getMagicule();
    }

    /** The race of this player if it is one of the armour's forms. */
    public static Optional<ArmorRace> armorRace(LivingEntity entity) {
        Optional<ManasRaceInstance> race = RaceAPI.getRaceFrom(entity).getRace();
        return race.isPresent() && race.get().getRace() instanceof ArmorRace armor ? Optional.of(armor) : Optional.empty();
    }

    /** One second of being worn. Public for the tests. */
    public static void second(ArmorLink.Link link) {
        ServerPlayer armor = link.armor;
        Optional<ArmorRace> race = armorRace(armor);
        if (race.isEmpty()) {
            ArmorLink.unequip(armor.getUUID(), ArmorLink.End.NO_LONGER_ARMOR);
            return;
        }
        Config config = Config.get();
        Config.ArmorForm form = race.get().settings();
        IExistence mine = TensuraStorages.getExistenceFrom(armor);
        IExistence theirs = TensuraStorages.getExistenceFrom(link.wearer);

        // What this second costs: being worn, and every support skill that is switched on.
        List<ManasSkillInstance> skills = ArmorSkills.switchedOn(armor);
        double drain = share(armor, form.magiculeDrainPercent);
        double cost = drain;
        for (ManasSkillInstance skill : skills) {
            cost += ((ArmorSupportSkill) skill.getSkill()).cost(skill, armor);
        }
        Boolean wearerPays = pay(mine, theirs, cost, config.armorWearerPaysTimes);
        if (wearerPays == null && !skills.isEmpty()) {
            // Neither can pay for the skills: they switch off, and the wearing alone is tried.
            for (ManasSkillInstance skill : skills) {
                skill.setToggled(false);
                skill.onToggleOff(armor);
            }
            SkillAPI.getSkillsFrom(armor).markDirty();
            skills = List.of();
            say(link, "tensura_skill_extras.armor.skills_off");
            wearerPays = pay(mine, theirs, drain, config.armorWearerPaysTimes);
        }
        if (wearerPays == null) {
            ArmorLink.unequip(armor.getUUID(), ArmorLink.End.OUT_OF_MAGICULES);
            return;
        }
        if (wearerPays != link.wearerPaying) {
            link.wearerPaying = wearerPays;
            if (wearerPays) {
                say(link, "tensura_skill_extras.armor.wearer_pays");
            }
        }

        // What the switched-on skills do.
        double armour = 0, toughness = 0, speed = 0, attackSpeed = 0, negate = 0;
        double theirMax = EnergyHelper.getMaxAura(link.wearer);
        for (ManasSkillInstance skill : skills) {
            ArmorSupportSkill s = (ArmorSupportSkill) skill.getSkill();
            Config.ArmorSkill n = s.settings();
            switch (s.key()) {
                case "reinforce" -> {
                    armour += armor.getAttributeValue(Attributes.ARMOR) * n.amount / 100.0;
                    toughness += armor.getAttributeValue(Attributes.ARMOR_TOUGHNESS) * n.amount2 / 100.0;
                }
                case "overdrive" -> { speed += n.amount / 100.0; attackSpeed += n.amount2 / 100.0; }
                case "aegis" -> negate += n.amount / 100.0;
                case "mend" -> link.wearer.heal((float) (armor.getMaxHealth() * n.amount / 100.0));
                case "soul_bond" -> {
                    if (theirs.getAura() < theirMax) {
                        theirs.setAura(Math.min(theirMax, theirs.getAura() + theirMax * n.amount / 100.0));
                    }
                }
                default -> { }
            }
            int used = skill.getOrCreateTag().getInt("secondsUsed") + 1;
            skill.getOrCreateTag().putInt("secondsUsed", used);
            if (used % 10 == 0) {
                skill.addMasteryPoint(armor);   // mastery comes with use
            }
        }
        if (!skills.isEmpty()) {
            SkillAPI.getSkillsFrom(armor).markDirty();
        }
        link.boost = skills.isEmpty() ? ArmorLink.Boost.NONE : new ArmorLink.Boost(armour, toughness, speed, attackSpeed, negate);
        ArmorLink.refresh(link);

        // Shared aura.
        double myMax = EnergyHelper.getMaxAura(armor);
        if (myMax > 0 && theirMax > 0) {
            // Aura above a maximum is left with its owner: only what fits is pooled.
            double myOver = Math.max(0, mine.getAura() - myMax), theirOver = Math.max(0, theirs.getAura() - theirMax);
            double pool = Math.max(0, mine.getAura() - myOver + theirs.getAura() - theirOver - theirMax * form.wearerAuraDrainPercent / 100.0);
            double full = pool / (myMax + theirMax);
            mine.setAura(myMax * full + myOver);
            theirs.setAura(theirMax * full + theirOver);
        }
        theirs.markDirty();

        // Counted for its evolutions and its skills: seconds worn, and each wearing once.
        ManasRaceInstance instance = RaceAPI.getRaceFrom(armor).getRace().get();
        instance.getOrCreateTag().putInt(ArmorRace.WORN_SECONDS, ArmorRace.wornSeconds(instance) + 1);
        if (!link.counted) {
            link.counted = true;
            instance.getOrCreateTag().putInt(ArmorSkills.TIMES_WORN, ArmorSkills.timesWorn(instance) + 1);
        }
        int taken = (int) link.bruised;
        if (taken > 0) {
            link.bruised -= taken;
            instance.getOrCreateTag().putInt(ArmorSkills.DAMAGE_TAKEN, ArmorSkills.damageTaken(instance) + taken);
        }
        instance.markDirty();
        mine.markDirty();
    }

    /**
     * Takes a second's magicules: from the armour if it has them, else from the wearer, so many times
     * over. Nobody is ever emptied (Tensura puts whoever reaches nothing to sleep). Returns false if the
     * armour paid, true if the wearer did, null if neither could (and then nothing was taken).
     */
    private static Boolean pay(IExistence armor, IExistence wearer, double cost, double wearerTimes) {
        if (cost <= 0) {
            return false;
        }
        if (armor.getMagicule() > cost) {
            armor.setMagicule(armor.getMagicule() - cost);
            return false;
        }
        if (wearer.getMagicule() > cost * wearerTimes) {
            wearer.setMagicule(wearer.getMagicule() - cost * wearerTimes);
            return true;
        }
        return null;
    }

    private static void say(ArmorLink.Link link, String message) {
        link.armor.sendSystemMessage(Component.translatable(message, link.wearer.getDisplayName()).withStyle(ChatFormatting.RED));
        if (link.wearer instanceof ServerPlayer wearer) {
            wearer.sendSystemMessage(Component.translatable(message + ".wearer", link.armor.getDisplayName()).withStyle(ChatFormatting.RED));
        }
    }
}
