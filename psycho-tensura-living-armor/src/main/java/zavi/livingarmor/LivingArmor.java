package zavi.livingarmor;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Psycho Tensura Living Armor: for Tensura: Reincarnated, a race that is a
 * spirit living in the armor it wears. This first start only registers
 * what the game itself must know early (entity types, sounds, packets);
 * everything that touches Tensura's classes waits for LateStart.
 */
public class LivingArmor implements ModInitializer {
    public static final String MOD_ID = "psycho_living_armor";
    public static final Logger LOG = LoggerFactory.getLogger("Psycho Tensura Living Armor");

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        Config.get();
        Sounds.register();
        Early.register();
    }
}
