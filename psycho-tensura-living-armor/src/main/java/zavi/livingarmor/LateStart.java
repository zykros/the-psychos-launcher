package zavi.livingarmor;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.DedicatedServerModInitializer;

/**
 * The second half of starting up. The game runs these "client" and
 * "server" starts after the ordinary start of every mod, Tensura's
 * included, and still in time to add to its lists. Tensura's skill and
 * race classes read its settings the moment they are first touched;
 * touching them before Tensura's own start breaks every Tensura skill,
 * and mods start in no promised order.
 */
public class LateStart implements ClientModInitializer, DedicatedServerModInitializer {
    @Override
    public void onInitializeClient() {
        Hook.init();
    }

    @Override
    public void onInitializeServer() {
        Hook.init();
    }
}
