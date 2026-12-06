package zavi.livingarmor.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/** Looking after one construct: repairs, new equipment, its role. */
public class WorkshopScreen extends Screen {
    final UUID id;

    public WorkshopScreen(UUID id) {
        super(Component.translatable("psycho_living_armor.workshop.title"));
        this.id = id;
    }
}
