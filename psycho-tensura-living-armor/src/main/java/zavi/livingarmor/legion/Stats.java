package zavi.livingarmor.legion;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import zavi.livingarmor.Config;
import zavi.livingarmor.Gear;
import zavi.livingarmor.Stage;

/**
 * What a set of equipment makes of a construct. Everything is read from
 * the items themselves (their attribute numbers, their wear, their
 * enchantments, Tensura's gear EP), so a better set is a stronger
 * construct whatever mod it came from, and a stronger construct costs
 * more to raise, to keep and to command. The same sums run in a player's
 * game for the estimate and on the server for the truth.
 */
public record Stats(double armor, double toughness, double knockback, double weapon, int enchants, double gearEP, double condition, double strength,
                    double health, double damage, double speed, double ep, double capacity, double create, double upkeep, double reserve) {

    public static Stats of(ItemStack[] gear, Stage stage, Construct.Role role, int rank) {
        Config.Legion n = Config.get().legion;
        double armor = 0, toughness = 0, knockback = 0, condition = 0, gearEP = 0;
        int enchants = 0, pieces = 0;
        for (int i = 0; i < 6; i++) {
            ItemStack stack = gear[i];
            if (stack.isEmpty()) {
                continue;
            }
            EquipmentSlot slot = Construct.SLOTS[i];
            armor += Gear.armor(stack, slot);
            toughness += Gear.toughness(stack, slot);
            knockback += Gear.knockback(stack, slot);
            enchants += Gear.enchantedness(stack);
            gearEP += GearEP.of(stack);
            if (i < 4) {
                condition += Gear.condition(stack);
                pieces++;
            }
        }
        condition = pieces == 0 ? 0 : condition / 4;
        double weapon = Gear.damage(gear[4]);
        boolean shield = gear[5].getItem() instanceof ShieldItem;
        double strength = armor + 2 * toughness + 10 * knockback + 1.5 * weapon + n.strengthPerEnchantLevel * enchants + (shield ? n.strengthForShield : 0)
                + n.strengthPerGearEPTenfold * Math.log10(1 + gearEP);
        int tier = stage == null ? 0 : stage.tier();
        double health = (n.healthBase + n.healthPerStrength * strength) * (n.wornShare + (1 - n.wornShare) * condition) * (1 + n.healthPerStage * tier);
        double damage = n.bareDamage + n.damagePerStage * tier;
        double speed = n.speed - Math.min(n.heaviestWeight, armor * n.weightPerArmorPoint);
        double ep = n.epPerStrength * strength * (1 + n.epPerStage * tier) + n.gearEPShare * gearEP;
        double capacity = Math.max(n.leastCapacity, Math.round(strength / n.strengthPerCapacityPoint * 2) / 2.0);
        Roles.Kind kind = Roles.of(role);
        health *= kind.health() * (1 + 0.02 * rank);
        damage *= kind.damage();
        speed *= kind.speed();
        capacity += kind.capacity();
        double create = n.createPerStrength * strength * kind.cost();
        double upkeep = n.upkeepPerCapacityPoint * capacity * (1 - 0.04 * rank);
        double reserve = (n.reserveBase + n.reservePerStrength * strength) * kind.reserve();
        return new Stats(armor, toughness, knockback, weapon, enchants, gearEP, condition, strength, Math.max(1, Math.min(1024, health)), damage, speed, ep,
                capacity, create, upkeep, reserve);
    }

    public static Stats of(Construct c, Stage stage) {
        return of(c.gear, stage, c.role, c.rank());
    }

    /** The blow with the weapon in hand, as the screens show it. */
    public double blow() {
        return damage + weapon;
    }
}
