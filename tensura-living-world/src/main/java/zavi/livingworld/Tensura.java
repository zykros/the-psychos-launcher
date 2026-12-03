package zavi.livingworld;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;

/**
 * Everything this mod asks of Tensura: Reincarnated, in one place. Tensura
 * is asked by name rather than built against, so the mod runs without it.
 * Names read from tensura-fabric 2.0.1.3 and manascore 4.0.0.2 (what the
 * pack has):
 * io.github.manasmods.tensura.storage.TensuraStorages.getExistenceFrom(LivingEntity).getEP(),
 * io.github.manasmods.manascore.race.api.RaceAPI.getRaceFrom(LivingEntity).getRace()
 * (an Optional of ManasRaceInstance, which has getRaceId()). Its creatures,
 * coins and goods are looked up by id in the game's own registries. If a
 * name is ever wrong, the answer is "unknown" and one warning is logged.
 */
public final class Tensura {
    static final String STORAGES = "io.github.manasmods.tensura.storage.TensuraStorages";
    static final String RACES = "io.github.manasmods.manascore.race.api.RaceAPI";
    /** The races a human kingdom takes for people; every other Tensura race is a monster to them. */
    static final Set<String> PEOPLE = Set.of("human", "enlightened_human", "human_saint", "divine_human", "dwarf", "enlightened_dwarf", "dwarf_saint", "divine_dwarf",
            "elf", "enlightened_elf", "elf_saint", "divine_elf");
    private static boolean complained;
    private static Boolean present;

    private Tensura() {}

    public static boolean present() {
        if (present == null) {
            try {
                Class.forName(STORAGES);
                present = true;
            } catch (ClassNotFoundException | LinkageError e) {
                present = false;
            }
        }
        return present;
    }

    /** Somebody's EP, or 0 when Tensura is not on the server (or cannot be asked). */
    public static double ep(LivingEntity entity) {
        return present() ? ep(STORAGES, entity) : 0;
    }

    public static double ep(String storagesClass, LivingEntity entity) {
        try {
            Method from = Class.forName(storagesClass).getMethod("getExistenceFrom", LivingEntity.class);
            Object existence = from.invoke(null, entity);
            if (existence == null) {
                return 0;
            }
            Object ep = from.getReturnType().getMethod("getEP").invoke(existence);
            return ep instanceof Number n && n.doubleValue() > 0 && !Double.isNaN(n.doubleValue()) ? n.doubleValue() : 0;
        } catch (ClassNotFoundException e) {
            return 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("how strong somebody is", e);
            return 0;
        }
    }

    /** How dangerous something is: its EP beside Tensura, else its health times 100 (an iron golem is 10,000). */
    public static double threat(LivingEntity entity) {
        double ep = ep(entity);
        return ep > 0 ? ep : entity.getMaxHealth() * 100;
    }

    /** A player's Tensura race ("slime", "human", "goblin"...), or "" without Tensura or before one is chosen. */
    public static String race(LivingEntity entity) {
        return present() ? race(RACES, entity) : "";
    }

    public static String race(String apiClass, LivingEntity entity) {
        try {
            Method from = Class.forName(apiClass).getMethod("getRaceFrom", LivingEntity.class);
            Object races = from.invoke(null, entity);
            Object race = races == null ? null : from.getReturnType().getMethod("getRace").invoke(races);
            if (!(race instanceof Optional<?> o) || o.isEmpty()) {
                return "";
            }
            Object id = o.get().getClass().getMethod("getRaceId").invoke(o.get());
            return id instanceof Identifier i ? i.getPath() : "";
        } catch (ClassNotFoundException e) {
            return "";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            complain("what race somebody is", e);
            return "";
        }
    }

    /** Whether the nations take this player for a monster. Without Tensura, or with no race yet, nobody is one. */
    public static boolean monster(LivingEntity entity) {
        String race = race(entity);
        return !race.isEmpty() && !PEOPLE.contains(race);
    }

    private static void complain(String what, Throwable e) {
        if (!complained) {
            complained = true;
            LivingWorld.LOG.warn("Could not ask Tensura {} ({}); the world will treat everyone alike", what, e.toString());
        }
    }

    /** A Tensura item, or the fallback where there is no such item. */
    public static ItemStack item(String id, int count, ItemStack fallback) {
        Optional<Item> item = Registries.ITEM.getOrEmpty(Identifier.of("tensura", id));
        return item.map(i -> new ItemStack(i, Math.min(count, i.getMaxCount()))).orElse(fallback);
    }

    /** Money: Tensura's bronze, silver and gold coins (100 to 1) where it is installed, emeralds and gold where it is not. */
    public static ItemStack coins(int bronze) {
        if (Registries.ITEM.containsId(Identifier.of("tensura", "bronze_coin"))) {
            return bronze >= 10000 ? item("gold_coin", bronze / 10000, ItemStack.EMPTY) : bronze >= 100 ? item("silver_coin", bronze / 100, ItemStack.EMPTY)
                    : item("bronze_coin", Math.max(1, bronze), ItemStack.EMPTY);
        }
        return bronze >= 2000 ? new ItemStack(Items.EMERALD_BLOCK, Math.min(64, bronze / 2000)) : new ItemStack(Items.EMERALD, Math.max(1, Math.min(64, bronze / 25)));
    }

    /** The coin a shop of this price class takes: 0 small change, 1 a fair sum, 2 a fortune. */
    public static Item coin(int tier) {
        String id = tier <= 0 ? "bronze_coin" : tier == 1 ? "silver_coin" : "gold_coin";
        return Registries.ITEM.getOrEmpty(Identifier.of("tensura", id)).orElse(tier <= 0 ? Items.IRON_NUGGET : tier == 1 ? Items.EMERALD : Items.EMERALD_BLOCK);
    }

    /** One of Tensura's own creatures by id ("goblin", "dwarf"), ready to place, or null where there is none. */
    public static Entity creature(ServerWorld world, String id) {
        Optional<EntityType<?>> type = Registries.ENTITY_TYPE.getOrEmpty(Identifier.of("tensura", id));
        try {
            return type.isPresent() ? type.get().create(world) : null;
        } catch (RuntimeException | LinkageError e) {
            complain("for a " + id, e);
            return null;
        }
    }
}
