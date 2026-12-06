package zavi.livingarmor.skill;

import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.tensura.ability.skill.Skill;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import zavi.livingarmor.Config;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.link.Links;
import zavi.livingarmor.net.Net;
import zavi.livingarmor.vessel.Vessel;

import java.util.List;

/**
 * One of the race's own skills (one class, told apart by the name each is
 * registered under). They do what the mod's keys and screens do, from
 * Tensura's skill slots:
 *
 * - Armor Vessel: nothing to press; pressed, it says how whole the body is.
 * - Symbiotic Possession: offers the armor to the player looked at; worn, it leaves.
 * - Armor Animation: opens the screen that raises a construct.
 * - Command: opens the wheel of orders, or (its second mode) the legion's screen.
 * - Emergency Recall: calls every construct that can hear to its owner's side.
 * - Sovereign's Domain: raises the domain where the Sovereign stands (see Domain).
 */
public class RaceSkill extends Skill {
    private final String key;

    public RaceSkill(String key) {
        super(SkillType.INTRINSIC);
        this.key = key;
    }

    public String key() {
        return key;
    }

    @Override
    public ResourceLocation getSkillIcon() {
        return LivingArmor.id("textures/skill/" + key + ".png");
    }

    @Override
    public boolean canInteractSkill(ManasSkillInstance instance, LivingEntity entity) {
        return entity.isSpectator() && instance.getMastery() >= 0 && ArmorSkills.usableWorn(entity, this) || super.canInteractSkill(instance, entity);
    }

    @Override
    public boolean canActivateSkill(ManasSkillInstance instance, LivingEntity entity, int mode) {
        return entity.isSpectator() && instance.getMastery() >= 0 && ArmorSkills.usableWorn(entity, this) || super.canActivateSkill(instance, entity, mode);
    }

    @Override
    public double getMagiculeCost(LivingEntity entity, ManasSkillInstance instance, int mode) {
        return 0;   // what each deed costs is taken by the deed itself
    }

    @Override
    public int getModes(ManasSkillInstance instance) {
        return key.equals(ArmorSkills.COMMAND) ? 2 : 1;
    }

    @Override
    public int nextMode(LivingEntity entity, ManasSkillInstance instance, int mode, boolean reverse) {
        return key.equals(ArmorSkills.COMMAND) ? 1 - Math.max(0, Math.min(1, mode)) : 0;
    }

    @Override
    public String getModeId(ManasSkillInstance instance, int mode) {
        if (key.equals(ArmorSkills.COMMAND)) {
            return mode == 1 ? "legion_command.legion" : "legion_command.orders";
        }
        return key;
    }

    private static void say(LivingEntity entity, Component what) {
        if (entity instanceof Player player) {
            player.displayClientMessage(what, true);
        }
    }

    @Override
    public void onPressed(ManasSkillInstance instance, LivingEntity entity, int keyNumber, int mode) {
        if (entity.level().isClientSide()) {
            return;
        }
        Stage stage = T.stage(entity);
        if (stage == null) {
            say(entity, Component.translatable("psycho_living_armor.skill.not_armor").withStyle(ChatFormatting.RED));
            return;
        }
        switch (key) {
            case ArmorSkills.VESSEL -> {
                Vessel.State state = Vessel.of(entity);
                say(entity, Component.translatable("psycho_living_armor.skill.vessel", state.pieces(), Math.round(Vessel.frailty(entity, stage) * 100)));
            }
            case ArmorSkills.POSSESSION -> {
                if (!(entity instanceof ServerPlayer player)) {
                    return;
                }
                if (Links.ofArmor(player.getUUID()) != null) {
                    Links.act(player, Links.LEAVE);
                    return;
                }
                LivingEntity target = ArmorSkills.lookedAt(player, Config.get().worn.range, e -> e instanceof Player);
                String why = target == null ? "not_player" : Links.ask(player, target);
                say(entity, why == null ? Component.translatable("psycho_living_armor.worn.asked", target.getDisplayName())
                        : Component.translatable("psycho_living_armor.worn.cannot." + why).withStyle(ChatFormatting.RED));
                if (why == null) {
                    instance.addMasteryPoint(entity);
                }
            }
            case ArmorSkills.ANIMATION -> {
                if (entity instanceof ServerPlayer player) {
                    Net.send(player, new Net.Open(Net.Open.RAISE));
                }
            }
            case ArmorSkills.COMMAND -> {
                if (entity instanceof ServerPlayer player) {
                    Net.send(player, new Net.Open(mode == 1 ? Net.Open.LEGION : Net.Open.ORDERS));
                }
            }
            case ArmorSkills.RECALL -> {
                Orders.Answer answer = Orders.give(entity, List.of(), Orders.Command.RECALL, null, null, 0);
                say(entity, answer.say(Orders.Command.RECALL));
                if (answer.obeyed() > 0) {
                    instance.addMasteryPoint(entity);
                    instance.setCoolDown(3, mode);
                    instance.markDirty();
                }
            }
            case ArmorSkills.DOMAIN -> {
                String why = Domain.raise(entity);
                if (why != null) {
                    say(entity, Component.translatable("psycho_living_armor.domain.cannot." + why).withStyle(ChatFormatting.RED));
                    return;
                }
                say(entity, Component.translatable("psycho_living_armor.domain.raised").withStyle(ChatFormatting.LIGHT_PURPLE));
                instance.addMasteryPoint(entity);
                instance.setCoolDown((int) Math.max(1, Config.get().domain.cooldown), mode);
                instance.markDirty();
            }
            default -> {
            }
        }
    }
}
