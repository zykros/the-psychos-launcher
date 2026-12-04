package zavi.skillextras.tensura.armor;

import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.tensura.ability.skill.Skill;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import zavi.skillextras.ArmorArts;
import zavi.skillextras.ArmorLink;
import zavi.skillextras.Config;
import zavi.skillextras.SkillExtras;

/**
 * One of the Living Armor's arts (one class, six skills, told apart by
 * the name they are registered under): a skill put in one of Tensura's
 * three slots and used with that slot's key from inside the wearer.
 *
 * Tensura refuses every skill to a spectator, which a worn armour is, so
 * an art allows itself to an armour that is a spectator; unworn it is
 * pressed like any skill and answers that it needs a wearer. What the art
 * does is in ArmorArts; here it is checked, paid for (a share of the
 * armour's maximum magicules, by its wearer three times over if the armour
 * cannot) and given its wait before the next use.
 */
public class ArmorActiveSkill extends Skill {
    private final String key;

    public ArmorActiveSkill(String key) {
        super(SkillType.INTRINSIC);
        this.key = key;
    }

    public String key() {
        return key;
    }

    public Config.ArmorArt settings() {
        return Config.get().armorArts().get(key);
    }

    @Override
    public ResourceLocation getSkillIcon() {
        return SkillExtras.id("textures/skill/intrinsic/armor_" + key + ".png");
    }

    private static boolean inside(ManasSkillInstance instance, LivingEntity entity) {
        return entity.isSpectator() && instance.getMastery() >= 0.0 && ArmorEnergy.armorRace(entity).isPresent();
    }

    @Override
    public boolean canInteractSkill(ManasSkillInstance instance, LivingEntity entity) {
        return inside(instance, entity) || super.canInteractSkill(instance, entity);
    }

    @Override
    public boolean canActivateSkill(ManasSkillInstance instance, LivingEntity entity, int mode) {
        return inside(instance, entity) || super.canActivateSkill(instance, entity, mode);
    }

    /** What one use (one second, for the one that is held) costs this armour: a quarter less once mastered. */
    public double cost(ManasSkillInstance instance, LivingEntity entity) {
        return ArmorEnergy.share(entity, settings().magiculeCostPercent) * (instance.isMastered(entity) ? 0.75 : 1.0);
    }

    @Override
    public double getMagiculeCost(LivingEntity entity, ManasSkillInstance instance, int mode) {
        return cost(instance, entity);
    }

    private boolean held() {
        return key.equals("transfusion");
    }

    @Override
    public boolean shouldTriggerReleaseOnHeldInterrupt(ManasSkillInstance instance, LivingEntity entity, int keyNumber, int mode) {
        return true;
    }

    /** The wearing this armour is in, or null with a word to the player about why the art cannot be used. */
    private ArmorLink.Link wearing(LivingEntity entity) {
        ArmorLink.Link link = entity instanceof ServerPlayer armor ? ArmorLink.linkOfArmor(armor.getUUID()) : null;
        if (link == null && entity instanceof Player player) {
            player.displayClientMessage(Component.translatable("tensura_skill_extras.armor.needs_wearer").withStyle(ChatFormatting.RED), true);
        }
        return link;
    }

    private boolean pay(ArmorLink.Link link, ManasSkillInstance instance) {
        if (ArmorEnergy.charge(link, cost(instance, link.armor))) {
            return true;
        }
        link.armor.displayClientMessage(Component.translatable("tensura_skill_extras.armor.art_no_magicules").withStyle(ChatFormatting.RED), true);
        return false;
    }

    @Override
    public void onPressed(ManasSkillInstance instance, LivingEntity entity, int keyNumber, int mode) {
        if (entity.level().isClientSide()) {
            return;
        }
        ArmorLink.Link link = wearing(entity);
        if (link == null || held()) {
            return;   // the held art does its work in onHeld
        }
        if (!pay(link, instance)) {
            return;
        }
        Config.ArmorArt a = settings();
        int ticks = (int) Math.round(a.seconds * 20);
        double attack = ArmorArts.attackOf(link);
        switch (key) {
            case "empower" -> ArmorArts.empower(link, attack * a.amount / 100.0, ticks);
            case "bulwark" -> ArmorArts.bulwark(link, ticks);
            case "aura_burst" -> ArmorArts.auraBurst(link, a.amount, attack * a.amount2 / 100.0, 0.6, ticks);
            case "retribution" -> ArmorArts.retribution(link, a.amount / 100.0, ticks);
            case "purge" -> ArmorArts.purge(link, a.amount / 100.0, ticks);
            default -> { }
        }
        ArmorArts.sound(link, key);
        instance.setCoolDown(instance.isMastered(entity) ? Math.max(1, a.cooldownSeconds * 3 / 4) : a.cooldownSeconds, mode);
        instance.addMasteryPoint(entity);
        instance.markDirty();
    }

    @Override
    public boolean onHeld(ManasSkillInstance instance, LivingEntity entity, int heldTicks, int mode) {
        if (!held() || entity.level().isClientSide()) {
            return held();
        }
        ArmorLink.Link link = entity instanceof ServerPlayer armor ? ArmorLink.linkOfArmor(armor.getUUID()) : null;
        if (link == null) {
            return false;
        }
        if (heldTicks % 20 != 0) {
            return true;
        }
        Config.ArmorArt a = settings();
        if (!pay(link, instance)) {
            return false;
        }
        if (!ArmorArts.transfuse(link, a.amount / 100.0, a.amount2 / 100.0)) {
            return false;   // nothing more to give, or nothing more needed
        }
        if (heldTicks == 0) {
            ArmorArts.sound(link, key);
        }
        if (heldTicks > 0 && heldTicks % 100 == 0) {
            instance.addMasteryPoint(entity);
        }
        return true;
    }

    @Override
    public void onRelease(ManasSkillInstance instance, LivingEntity entity, int heldTicks, int keyNumber, int mode) {
        if (held() && !entity.level().isClientSide() && heldTicks > 0) {
            instance.setCoolDown(settings().cooldownSeconds, mode);
            instance.markDirty();
        }
    }
}
