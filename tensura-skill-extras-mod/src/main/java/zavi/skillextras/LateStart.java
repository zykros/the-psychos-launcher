package zavi.skillextras;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.DedicatedServerModInitializer;

/**
 * The second half of starting up. The game runs these "client" and
 * "server" starts after the ordinary start of every mod, Tensura's
 * included, and still in time to add to its skill list. See
 * SkillExtras.registerSkills for why the skills wait for this.
 */
public class LateStart implements ClientModInitializer, DedicatedServerModInitializer {
    @Override
    public void onInitializeClient() {
        SkillExtras.registerSkills();
    }

    @Override
    public void onInitializeServer() {
        SkillExtras.registerSkills();
    }
}
