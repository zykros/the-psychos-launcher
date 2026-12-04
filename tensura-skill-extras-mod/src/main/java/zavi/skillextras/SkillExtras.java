package zavi.skillextras;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tensura Skill Extras: for Tensura: Reincarnated, two skills that only
 * slimes have and the Living Armor race. Everything that touches Tensura is in the "tensura" package and is
 * only loaded when Tensura is installed; the slowing (Pressure) and the
 * look of the aura (AuraVisual) are plain Minecraft, so they can be tested
 * without it.
 */
public class SkillExtras implements ModInitializer {
    public static final String MOD_ID = "tensura_skill_extras";
    public static final Logger LOG = LoggerFactory.getLogger("Tensura Skill Extras");

    /** The pictures the aura is made of. Never handed out: they exist to be shown by display entities. */
    public static final Item AURA_FLAME = new Item(new Item.Properties());
    public static final Item AURA_RING = new Item(new Item.Properties());

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.ITEM, id("aura_flame"), AURA_FLAME);
        Registry.register(BuiltInRegistries.ITEM, id("aura_ring"), AURA_RING);

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Pressure.tick(server);
            AuraVisual.tick(server);
            ArmorLink.tick(server);
            PossessionDuel.tick(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            Pressure.clear(server);
            AuraVisual.clear();
            ArmorLink.clear(server);
            PossessionDuel.clear();
        });
        Sounds.register();
        ArmorLink.register();
        DuelNet.register();
        PossessionDuel.register();
        ArmorCommand.register();
        ServerEntityEvents.ENTITY_LOAD.register(AuraVisual::onLoad);
    }

    /**
     * Registers the skills. This must not happen before Tensura has started:
     * Tensura's skill classes read its settings the moment they are first
     * touched, and touching them too early leaves every Tensura skill
     * without settings for good. Mods start in no promised order, so this
     * runs from LateStart, which the game calls after every mod has started.
     */
    static void registerSkills() {
        if (FabricLoader.getInstance().isModLoaded("tensura")) {
            zavi.skillextras.tensura.TensuraHook.init();
        } else {
            LOG.warn("Tensura: Reincarnated is not installed, so Tensura Skill Extras adds no skills.");
        }
    }
}
