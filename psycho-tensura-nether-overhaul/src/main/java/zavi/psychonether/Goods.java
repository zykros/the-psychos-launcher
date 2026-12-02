package zavi.psychonether;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.Optional;

/**
 * Tensura's own things, as goods for the capital's shops and rewards for
 * its bounties: magisteel, mithril, adamantite and hihi'irokane, its
 * healing and arcane potions, its magic crystals. Each is named by its
 * Tensura id (read from tensura-fabric 2.0.1.5) and looked up when it is
 * wanted; on a server without Tensura, or if Tensura ever renames one,
 * the ordinary thing given beside it is used instead, so a shop never has
 * an empty shelf.
 */
public final class Goods {
    private Goods() {}

    /** A Tensura item, or the fallback where there is no such item. */
    public static ItemStack tensura(String id, int count, ItemStack fallback) {
        return of("tensura", id, count, fallback);
    }

    public static ItemStack of(String mod, String id, int count, ItemStack fallback) {
        Optional<Item> item = Registries.ITEM.getOrEmpty(Identifier.of(mod, id));
        return item.map(i -> new ItemStack(i, Math.min(count, i.getMaxCount()))).orElse(fallback);
    }
}
