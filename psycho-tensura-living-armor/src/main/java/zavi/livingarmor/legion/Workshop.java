package zavi.livingarmor.legion;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import zavi.livingarmor.Config;
import zavi.livingarmor.Gear;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;

/**
 * Looking after a construct: its role, its reserve, its repairs and its
 * equipment.
 *
 * Nothing here makes an item or durability from nothing. A repair uses up
 * the piece's own repair material (or another of the same item) and
 * magicules; a new piece leaves the owner's pack as the old one is
 * destroyed; and what a construct has learnt stays with it through both.
 * The plans (what a repair or a new piece would take) are worked out by
 * the same code in a player's game for the screen and on the server for
 * the deed; the server never takes the game's word for them.
 */
public final class Workshop {
    private Workshop() {}

    /** Gives a construct a role. Null if done, else why not. */
    static String role(LivingEntity owner, Stage stage, Construct c, int number) {
        if (number < 0 || number >= Construct.Role.values().length) {
            return "nothing";
        }
        Construct.Role role = Construct.Role.values()[number];
        if (!stage.atLeast(Roles.of(role).from())) {
            return "locked";
        }
        if (role == c.role) {
            return null;
        }
        // a dearer role must fit the command that is free, and the difference in its making is paid
        double before = Stats.of(c, stage).capacity();
        Construct.Role old = c.role;
        c.role = role;
        Stats after = Stats.of(c, stage);
        if (c.life != Construct.Life.DORMANT
                && Legion.used(owner.getServer(), c.owner, stage) > Legion.capacity(owner, stage) + 1.0e-6 && after.capacity() > before) {
            c.role = old;
            return "no_capacity";
        }
        double extra = Math.max(0, Economy.create(T.maxMagicule(owner), stage.numbers().capacity, after) - c.invested);
        if (!T.pay(owner, extra)) {
            c.role = old;
            return "no_magicules";
        }
        c.invested += extra;
        c.reserve = Math.min(c.reserve, after.reserve());
        ConstructEntity body = Legion.body(c.id);
        if (body != null) {
            body.restat();
        }
        return null;
    }

    /** The spells a Spellbound Armor can be given. */
    public static final String[] SPELLS = {"bolt", "ward", "mend"};

    /** Gives a Spellbound Armor its spell by number, or the next one for -1. Null if done, else why not. */
    static String spell(Construct c, int number) {
        if (c.role != Construct.Role.SPELLBOUND) {
            return "locked";
        }
        int now = java.util.Arrays.asList(SPELLS).indexOf(c.spell);
        int next = number < 0 ? (Math.max(0, now) + 1) % SPELLS.length : number;
        if (next >= SPELLS.length) {
            return "nothing";
        }
        c.spell = SPELLS[next];
        return null;
    }

    /** Gives a construct magicules for its reserve: "percent" of what it lacks, from its owner's own. */
    static String fill(LivingEntity owner, Stage stage, Construct c, int percent) {
        double most = Stats.of(c, stage).reserve();
        double lacks = Math.max(0, most - c.reserve) * Math.max(1, Math.min(100, percent)) / 100.0;
        if (lacks < 1) {
            return "nothing";
        }
        double given = T.take(owner, lacks);
        if (given < 1) {
            return "no_magicules";
        }
        c.reserve = Math.min(most, c.reserve + given);
        if (c.reserve > 0) {
            c.emptySince = 0;
        }
        return null;
    }

    // ---- the forge ----

    public static final int REPAIR = 0, REPLACE = 1, MEND = 2;

    /** What repairing a piece would take: the pack slot of the material, whether that is another of the same item, the durability restored and the magicules. */
    public record Repair(int slot, boolean same, int restored, double magicules) {}

    /** Works out a repair from what the pack holds. Null if the piece is whole, cannot wear, or there is nothing to repair it with. Changes nothing. */
    public static Repair repair(Inventory pack, ItemStack piece) {
        return repair(pack, piece, 1);
    }

    /** The same, with material going "further" times as far (Armorer's field repair). */
    public static Repair repair(Inventory pack, ItemStack piece, double further) {
        if (piece.isEmpty() || !piece.isDamageableItem() || piece.getDamageValue() <= 0) {
            return null;
        }
        Config.Forge n = Config.get().forge;
        int worn = piece.getDamageValue(), most = piece.getMaxDamage();
        int slot = -1, restored = 0;
        boolean same = false;
        for (int i = 0; i < 36 && slot < 0; i++) {
            ItemStack stack = pack.getItem(i);
            if (!stack.isEmpty() && piece.getItem().isValidRepairItem(piece, stack)) {
                slot = i;
                restored = (int) Math.ceil(most * n.repairPercentPerMaterial / 100.0 * further);
            }
        }
        for (int i = 0; i < 36 && slot < 0; i++) {
            ItemStack stack = pack.getItem(i);
            if (!stack.isEmpty() && stack.is(piece.getItem()) && stack.isDamageableItem()) {
                slot = i;
                same = true;
                restored = stack.getMaxDamage() - stack.getDamageValue() + (int) Math.ceil(most * n.sameItemBonusPercent / 100.0);
            }
        }
        if (slot < 0) {
            return null;
        }
        restored = Math.max(1, Math.min(worn, restored));
        return new Repair(slot, same, restored, restored * n.repairMagiculePerPoint * (1 + n.repairMorePerEnchantLevel * Gear.enchantedness(piece)));
    }

    /** What putting this stack in this place would cost in magicules, or a word for why it cannot be done. Changes nothing. */
    public record Swap(String why, double magicules, Stats after) {}

    public static Swap swap(double greatest, Stage stage, ItemStack[] gear, Construct.Role role, int rank, double invested, int place, ItemStack with,
                            double freeCapacity, boolean serving) {
        if (place < 0 || place >= 6 || !Legion.fits(with, place)) {
            return new Swap("no_fit", 0, null);
        }
        ItemStack[] next = gear.clone();
        Stats before = Stats.of(gear, stage, role, rank);
        next[place] = with.copyWithCount(1);
        Stats after = Stats.of(next, stage, role, rank);
        if (serving && after.capacity() - before.capacity() > freeCapacity + 1.0e-6) {
            return new Swap("no_capacity", 0, after);
        }
        double anew = Economy.create(greatest, stage.numbers().capacity, after);
        return new Swap(null, Math.max(anew * Config.get().forge.replaceCostShare, anew - invested), after);
    }

    /** What mending a construct's body to whole would cost. */
    public static double mend(double health, double most, Stage stage) {
        return Math.max(0, most - health) * Config.get().forge.mendMagiculePerHealth * (1 + Config.get().legion.healthPerStage * stage.tier());
    }

    private static ItemStack piece(Construct c, int place) {
        ConstructEntity body = Legion.body(c.id);
        return body != null ? body.getItemBySlot(Construct.SLOTS[place]) : c.gear[place];
    }

    /** Whether a construct can be worked on by its owner now: null, or why not. */
    static String atHand(LivingEntity owner, Construct c) {
        if (c.life == Construct.Life.ATTACHED) {
            return "attached";
        }
        Config.Forge n = Config.get().forge;
        if (owner.level().getGameTime() - c.lastFight < (long) (n.afterFightSeconds * 20) && c.lastFight > 0) {
            return "fighting";
        }
        if (c.life == Construct.Life.DORMANT) {
            return null;
        }
        ConstructEntity body = Legion.body(c.id);
        if (body == null || body.level() != owner.level() || body.distanceToSqr(owner) > n.reach * n.reach) {
            return "far";
        }
        return null;
    }

    /**
     * The owner's game asks for work on a construct: a repair of a piece,
     * a new piece from a pack slot, or the mending of its body. Null if it
     * was done, else a word for why not; on anything but null nothing has
     * changed at all.
     */
    public static String forge(ServerPlayer owner, java.util.UUID id, int action, int place, int slot) {
        Stage stage = T.stage(owner);
        if (stage == null) {
            return "not_armor";
        }
        if (!owner.isAlive() || owner.isSpectator()) {
            return "not_now";
        }
        Construct c = Legion.state(owner.getServer()).get(id);
        if (c == null || !c.owner.equals(owner.getUUID())) {
            return "nothing";
        }
        String why = atHand(owner, c);
        if (why != null) {
            return why;
        }
        ConstructEntity body = Legion.body(c.id);
        if (body != null) {
            body.store();
        }
        Inventory pack = owner.getInventory();
        switch (action) {
            case REPAIR -> {
                if (place < 0 || place >= 6) {
                    return "nothing";
                }
                ItemStack piece = piece(c, place);
                if (piece.isEmpty() || !piece.isDamageableItem() || piece.getDamageValue() <= 0) {
                    return "whole";
                }
                Repair plan = repair(pack, piece);
                if (plan == null) {
                    return "no_material";
                }
                if (!T.pay(owner, plan.magicules() * Bonus.forge(owner))) {
                    return "no_magicules";
                }
                pack.removeItem(plan.slot(), 1);
                piece.setDamageValue(piece.getDamageValue() - plan.restored());
            }
            case REPLACE -> {
                if (place < 0 || place >= 6 || slot < 0 || slot >= pack.getContainerSize() || slot >= 36 && slot != 40) {
                    return "no_fit";
                }
                boolean serving = c.life != Construct.Life.DORMANT;
                double free = Legion.capacity(owner, stage) - Legion.used(owner.getServer(), c.owner, stage);
                Swap plan = swap(T.maxMagicule(owner), stage, c.gear, c.role, c.rank(), c.invested, place, pack.getItem(slot), free, serving);
                if (plan.why() != null) {
                    return plan.why();
                }
                if (!T.pay(owner, plan.magicules() * Bonus.forge(owner))) {
                    return "no_magicules";
                }
                double part = c.health < 0 ? 1 : c.health / Math.max(1, Stats.of(c, stage).health());
                ItemStack with = pack.removeItem(slot, 1);
                // the old piece is gone for good: it is simply written over, here and on the body
                c.gear[place] = with;
                if (body != null) {
                    body.setItemSlot(Construct.SLOTS[place], with.copy());
                }
                c.invested += plan.magicules() * Bonus.forge(owner);
                c.reserve = Math.min(c.reserve, plan.after().reserve());
                if (c.health >= 0) {
                    c.health = Math.max(1, Math.min(1, part) * plan.after().health());
                }
                if (body != null) {
                    body.restat();
                    body.setHealth((float) Math.max(1, Math.min(body.getMaxHealth(), c.health)));
                }
            }
            case MEND -> {
                double most = Stats.of(c, stage).health(), health = body != null ? body.getHealth() : c.health < 0 ? most : c.health;
                if (most - health < 0.5) {
                    return "whole";
                }
                if (!T.pay(owner, mend(health, most, stage) * Bonus.forge(owner))) {
                    return "no_magicules";
                }
                c.health = most;
                if (body != null) {
                    body.setHealth(body.getMaxHealth());
                }
            }
            default -> {
                return "nothing";
            }
        }
        if (body != null) {
            body.restat();
            body.store();
            body.sync();
        }
        if (action != MEND) {
            zavi.livingarmor.race.Deeds.add(owner, zavi.livingarmor.race.Deeds.FORGED, 1);
            zavi.livingarmor.Sounds.at(owner, "forge", 0.8f, 1f);
        }
        Legion.state(owner.getServer()).setDirty();
        owner.inventoryMenu.broadcastChanges();
        return null;
    }
}
