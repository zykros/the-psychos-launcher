package zavi.psychotokens.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import zavi.psychotokens.pets.PetNet;
import zavi.psychotokens.pets.Pets;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The player's game's side of the pets: it keeps the latest numbers the
 * server sent (tokens, which pets are owned, the storage), opens the pet
 * screen when told to, and passes on what the player clicks.
 */
public final class PetClient {
    /** One pull's result, as the server reported it. */
    public record Pulled(Pets.Pet pet, boolean isNew, int gain) {}

    public static int tokens, capsules, price = 5, level = 1, progress, needed = 1, capacity = 9, used, pity = 90;
    public static String active = "", waiting = ""; // waiting: where the pet waits at a grave, or ""
    public static boolean pickup = true;
    public static final Map<String, Integer> owned = new HashMap<>();
    public static final double[] odds = {0.7, 0.23, 0.06, 0.009, 0.001};

    private PetClient() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(PetNet.Tell.ID, (tell, context) -> context.client().execute(() -> heard(context.client(), tell.json())));
    }

    public static void ask(int what, String which) {
        if (ClientPlayNetworking.canSend(PetNet.Ask.ID)) {
            ClientPlayNetworking.send(new PetNet.Ask(what, which == null ? "" : which));
        }
    }

    private static void heard(MinecraftClient client, String json) {
        JsonObject o;
        try {
            o = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        tokens = o.get("tokens").getAsInt();
        capsules = o.get("capsules").getAsInt();
        price = o.get("price").getAsInt();
        active = o.get("active").getAsString();
        pickup = o.get("pickup").getAsBoolean();
        level = o.get("level").getAsInt();
        progress = o.get("progress").getAsInt();
        needed = o.get("needed").getAsInt();
        capacity = o.get("capacity").getAsInt();
        used = o.get("used").getAsInt();
        pity = o.get("pity").getAsInt();
        waiting = o.has("waiting") ? o.get("waiting").getAsString() : "";
        owned.clear();
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("owned").entrySet()) {
            owned.put(e.getKey(), e.getValue().getAsInt());
        }
        if (o.has("odds")) {
            for (int i = 0; i < odds.length && i < o.getAsJsonArray("odds").size(); i++) {
                odds[i] = o.getAsJsonArray("odds").get(i).getAsDouble();
            }
        }
        GachaScreen screen = client.currentScreen instanceof GachaScreen g ? g : null;
        if (screen == null && o.get("open").getAsBoolean()) {
            screen = new GachaScreen();
            client.setScreen(screen);
        }
        if (screen == null) {
            return;
        }
        if (o.has("pulls")) {
            List<Pulled> pulls = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("pulls")) {
                JsonObject r = e.getAsJsonObject();
                Pets.Pet pet = Pets.byId(r.get("id").getAsString());
                if (pet != null) {
                    pulls.add(new Pulled(pet, r.get("isNew").getAsBoolean(), r.get("gain").getAsInt()));
                }
            }
            screen.reveal(pulls);
        }
        if (o.has("problem")) {
            screen.say(o.get("problem").getAsString());
        }
    }
}
