package zavi.livingarmor.skill;

import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.tensura.ability.skill.Skill;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import zavi.livingarmor.Config;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Economy;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Stats;
import zavi.livingarmor.legion.Workshop;
import zavi.livingarmor.race.Deeds;

/**
 * The Unique Skill Armorer. Three of its seven arts are used by hand, as
 * modes of the skill:
 *
 * - Analyze Equipment: what the armor looked at (a construct's, anyone's,
 *   or with nothing looked at one's own) amounts to, and what it would be
 *   as a construct.
 * - Spiritual Imbuement: pours magicules into one's construct, filling its
 *   reserve and steadying it against blows for a while.
 * - Spiritual Repair: repairs one's construct, or one's own vessel, in the
 *   field: the same material as the workshop asks, going further, and the
 *   construct's body mended for magicules.
 *
 * The other four (Armor Manipulation, Shared Armament, Tactical Network,
 * Parallel Command) are always at work while the skill is had: see Powers.
 * It does nothing for anyone who is not a Living Armor.
 */
public class ArmorerSkill extends Skill {
    public static final int ANALYZE = 0, IMBUE = 1, REPAIR = 2;

    public ArmorerSkill() {
        super(SkillType.UNIQUE);
    }

    @Override
    public ResourceLocation getSkillIcon() {
        return LivingArmor.id("textures/skill/armorer.png");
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
    public int getModes(ManasSkillInstance instance) {
        return 3;
    }

    @Override
    public int nextMode(LivingEntity entity, ManasSkillInstance instance, int mode, boolean reverse) {
        return ((mode + (reverse ? -1 : 1)) % 3 + 3) % 3;
    }

    @Override
    public String getModeId(ManasSkillInstance instance, int mode) {
        return switch (mode) {
            case IMBUE -> "armorer.imbue";
            case REPAIR -> "armorer.repair";
            default -> "armorer.analyze";
        };
    }

    @Override
    public double getMagiculeCost(LivingEntity entity, ManasSkillInstance instance, int mode) {
        return 0;   // each art takes what it costs itself
    }

    @Override
    public void onPressed(ManasSkillInstance instance, LivingEntity entity, int keyNumber, int mode) {
        if (entity.level().isClientSide()) {
            return;
        }
        Stage stage = T.stage(entity);
        if (stage == null) {
            say(entity, "not_armor");
            return;
        }
        boolean done = switch (mode) {
            case IMBUE -> imbue(instance, entity, stage);
            case REPAIR -> repair(instance, entity, stage);
            default -> analyze(entity, stage);
        };
        if (done) {
            instance.addMasteryPoint(entity);
            instance.setCoolDown(mode == ANALYZE ? 1 : (int) Config.get().armorer.cooldownSeconds, mode);
            instance.markDirty();
        }
    }

    private static ConstructEntity mine(LivingEntity entity) {
        return ArmorSkills.lookedAt(entity, Config.get().armorer.reach, e -> e instanceof ConstructEntity body && entity.getUUID().equals(body.getOwnerUUID()))
                instanceof ConstructEntity body ? body : null;
    }

    // ---- Analyze Equipment ----

    /** Tells the player what a set of equipment amounts to. Public so a test can read it. */
    public static java.util.List<Component> report(LivingEntity reader, Stage stage, LivingEntity of) {
        java.util.List<Component> lines = new java.util.ArrayList<>();
        ItemStack[] gear = new ItemStack[6];
        for (int i = 0; i < 6; i++) {
            gear[i] = of.getItemBySlot(Construct.SLOTS[i]);
        }
        Construct record = of instanceof ConstructEntity body ? body.record : null;
        Stage reckon = of instanceof ConstructEntity body && body.stage != null ? body.stage : stage;
        Stats s = Stats.of(gear, reckon, record == null ? Construct.Role.NONE : record.role, record == null ? 0 : record.rank());
        lines.add(Component.translatable("psycho_living_armor.armorer.report.title", of.getDisplayName()).withStyle(ChatFormatting.GOLD));
        for (int i = 0; i < 6; i++) {
            if (gear[i].isEmpty()) {
                continue;
            }
            MutableComponent line = Component.literal(" ").append(gear[i].getHoverName());
            if (gear[i].isDamageableItem()) {
                line.append(Component.translatable("psycho_living_armor.armorer.report.wear", gear[i].getMaxDamage() - gear[i].getDamageValue(), gear[i].getMaxDamage()));
            }
            int levels = zavi.livingarmor.Gear.enchantedness(gear[i]);
            if (levels > 0) {
                line.append(Component.translatable("psycho_living_armor.armorer.report.enchants", levels));
            }
            lines.add(line.withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("psycho_living_armor.armorer.report.sum", Math.round(s.armor()), fmt(s.toughness()), fmt(s.weapon()), Math.round(s.gearEP()))
                .withStyle(ChatFormatting.WHITE));
        int pieces = 0;
        for (int i = 0; i < 4; i++) {
            pieces += Legion.fits(gear[i], i) ? 1 : 0;
        }
        if (record != null) {
            lines.add(Component.translatable("psycho_living_armor.armorer.report.construct", Math.round(of.getHealth()), Math.round(s.health()), fmt(s.blow()),
                    Math.round(s.ep()), Math.round(record.reserve), Math.round(s.reserve()), record.kills, record.rank()).withStyle(ChatFormatting.AQUA));
        } else if (pieces == 4) {
            lines.add(Component.translatable("psycho_living_armor.armorer.report.would", Math.round(s.health()), fmt(s.blow()), Math.round(s.ep()), fmt(s.capacity()),
                    Math.round(Economy.create(T.maxMagicule(reader), stage.numbers().capacity, s))).withStyle(ChatFormatting.AQUA));
        } else {
            lines.add(Component.translatable("psycho_living_armor.armorer.report.not_a_set", pieces).withStyle(ChatFormatting.DARK_AQUA));
        }
        return lines;
    }

    private static String fmt(double value) {
        return Math.abs(value - Math.round(value)) < 0.05 ? String.valueOf(Math.round(value)) : String.format(java.util.Locale.ROOT, "%.1f", value);
    }

    private boolean analyze(LivingEntity entity, Stage stage) {
        LivingEntity seen = ArmorSkills.lookedAt(entity, Config.get().armorer.reach * 2, e -> true);
        if (entity instanceof Player player) {
            for (Component line : report(entity, stage, seen == null ? entity : seen)) {
                player.sendSystemMessage(line);
            }
        }
        return true;
    }

    // ---- Spiritual Imbuement ----

    private boolean imbue(ManasSkillInstance instance, LivingEntity entity, Stage stage) {
        ConstructEntity body = mine(entity);
        if (body == null || body.record == null) {
            say(entity, "no_construct");
            return false;
        }
        return imbue(entity, stage, body, instance.isMastered(entity));
    }

    /** Pours magicules into a construct. Public so a test can do it without a skill slot. */
    public static boolean imbue(LivingEntity owner, Stage stage, ConstructEntity body, boolean mastered) {
        Config.Armorer n = Config.get().armorer;
        Construct c = body.record;
        Stats s = Stats.of(c, stage);
        double lacks = Math.max(0, s.reserve() - c.reserve), cost = T.maxMagicule(owner) * n.imbuePercent / 100.0 + lacks;
        if (!T.pay(owner, cost)) {
            say(owner, "no_magicules");
            return false;
        }
        c.reserve = s.reserve();
        c.emptySince = 0;
        c.imbuedUntil = body.level().getGameTime() + (long) (n.imbueSeconds * 20 * (mastered ? n.masteredTimes : 1));
        body.sync();
        if (body.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ENCHANT, body.getX(), body.getY() + 1.2, body.getZ(), 30, 0.4, 0.6, 0.4, 0.5);
            level.playSound(null, body.blockPosition(), zavi.livingarmor.Sounds.of("imbue"), SoundSource.PLAYERS, 0.9f, 1f);
        }
        return true;
    }

    // ---- Spiritual Repair ----

    private boolean repair(ManasSkillInstance instance, LivingEntity entity, Stage stage) {
        if (!(entity instanceof Player player)) {
            return false;
        }
        ConstructEntity body = mine(entity);
        int mended = repair(player, stage, body);
        if (mended == 0) {
            say(entity, body == null ? "nothing_self" : "nothing_construct");
        }
        return mended > 0;
    }

    /**
     * Repairs every worn piece of one's construct (or with none, of one's
     * own vessel) that there is material and magicules for, and mends a
     * construct's body. Says how many things were set right.
     */
    public static int repair(Player owner, Stage stage, ConstructEntity body) {
        Config.Armorer n = Config.get().armorer;
        Inventory pack = owner.getInventory();
        LivingEntity target = body == null ? owner : body;
        if (body != null && (body.record == null || body.record.life != Construct.Life.ACTIVE)) {
            return 0;
        }
        int mended = 0;
        EquipmentSlot[] slots = body == null ? zavi.livingarmor.Gear.ARMOR : Construct.SLOTS;
        for (EquipmentSlot slot : slots) {
            ItemStack piece = target.getItemBySlot(slot);
            Workshop.Repair plan = Workshop.repair(pack, piece, n.repairGoesFurther);
            if (plan == null || !T.pay(owner, plan.magicules() * zavi.livingarmor.legion.Bonus.forge(owner))) {
                continue;
            }
            pack.removeItem(plan.slot(), 1);
            piece.setDamageValue(piece.getDamageValue() - plan.restored());
            mended++;
        }
        if (body != null) {
            double cost = Workshop.mend(body.getHealth(), body.getMaxHealth(), stage);
            if (body.getMaxHealth() - body.getHealth() >= 0.5f && T.pay(owner, cost * zavi.livingarmor.legion.Bonus.forge(owner))) {
                body.setHealth(body.getMaxHealth());
                mended++;
            }
            if (mended > 0) {
                body.restat();
                body.store();
                body.sync();
            }
        }
        if (mended > 0) {
            Deeds.add(owner, Deeds.FORGED, 1);
            owner.inventoryMenu.broadcastChanges();
            if (target.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.WAX_OFF, target.getX(), target.getY() + 1, target.getZ(), 16, 0.4, 0.6, 0.4, 0.2);
                level.playSound(null, target.blockPosition(), zavi.livingarmor.Sounds.of("forge"), SoundSource.PLAYERS, 0.8f, 1f);
            }
        }
        return mended;
    }

    private static void say(LivingEntity entity, String key) {
        if (entity instanceof Player player) {
            player.displayClientMessage(Component.translatable("psycho_living_armor.armorer." + key).withStyle(ChatFormatting.RED), true);
        }
    }
}
