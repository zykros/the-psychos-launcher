package zavi.livingarmor;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.net.Net;

/** What the game itself must be told at the ordinary start: entity types, sounds, packets. Nothing of Tensura's. */
public final class Early {
    private Early() {}

    /** The body of an animated armor. Never saved with its chunk: the legion's own records are what last. */
    public static final EntityType<ConstructEntity> CONSTRUCT = Registry.register(BuiltInRegistries.ENTITY_TYPE, LivingArmor.id("animated_armor"),
            EntityType.Builder.<ConstructEntity>of(ConstructEntity::new, MobCategory.MISC).sized(0.6f, 1.95f).eyeHeight(1.74f).clientTrackingRange(10)
                    .updateInterval(3).noSave().build("animated_armor"));

    static void register() {
        FabricDefaultAttributeRegistry.register(CONSTRUCT, ConstructEntity.attributes());
        Net.register();
    }
}
