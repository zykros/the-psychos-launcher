package zavi.psychotokens;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Rarity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.TeleportTarget;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The warps, bought in the shop and used once each. Psycho Death takes its
 * owner to one of their saved death points and keeps them from harm for
 * five seconds; Psycho Home takes them to their saved spawn; Psycho Portal
 * opens a way between here and home for everyone (Portals); Psycho Summon
 * asks everyone to come (Summons).
 *
 * Each is an echo shard with a hidden mark, like the token is a nugget.
 */
public final class Warp {
    public enum Kind {
        DEATH("psycho_death", "Psycho Death", 7702, Formatting.RED, List.of(
                "Warps you to one of your saved death points.",
                "You cannot be hurt for 5 seconds after arriving.")),
        HOME("psycho_home", "Psycho Home", 7703, Formatting.AQUA, List.of(
                "Warps you back to your home (your saved spawn).")),
        PORTAL("psycho_portal", "Psycho Portal", 7704, Formatting.LIGHT_PURPLE, List.of(
                "Opens a portal between here and your home.",
                "Anyone can walk through, both ways, for 5 minutes.")),
        SUMMON("psycho_summon", "Psycho Summon", 7705, Formatting.GOLD, List.of(
                "Asks every player to join you here.",
                "Each one answers yes or no."));

        private final String mark;
        public final String title;
        /** Which picture players who have the mod see. */
        public final int model;
        private final Formatting colour;
        private final List<String> lore;

        Kind(String mark, String title, int model, Formatting colour, List<String> lore) {
            this.mark = mark;
            this.title = title;
            this.model = model;
            this.colour = colour;
            this.lore = lore;
        }

        /** The id a shop offer uses (it is not a kind of item the game knows). */
        public String shopId() {
            return "psychotokens:" + mark;
        }
    }

    /** The single Psycho Warp of versions before 1.3.0. One still being carried works as a Psycho Death. */
    private static final String OLD_MARK = "psycho_warp";
    public static final String OLD_SHOP_ID = "psychotokens:psycho_warp";
    public static final int SAFE_TICKS = 100; // five seconds

    /** Who is safe from harm, and until which server tick. */
    private static final Map<UUID, Integer> safeUntil = new ConcurrentHashMap<>();

    private Warp() {}

    public static ItemStack create(Kind kind, int count) {
        ItemStack stack = new ItemStack(Items.ECHO_SHARD, Math.max(1, Math.min(64, count)));
        NbtCompound tag = new NbtCompound();
        tag.putBoolean(kind.mark, true);
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(tag));
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal(kind.title).styled(s -> s.withColor(kind.colour).withBold(true).withItalic(false)));
        List<Text> lore = new java.util.ArrayList<>();
        for (String line : kind.lore) {
            lore.add(Text.literal(line).styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
        }
        String how = kind == Kind.DEATH ? "Right-click to choose where. Used up when you go." : "Right-click to use it at once. Used up when you do.";
        lore.add(Text.literal(how).styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)));
        stack.set(DataComponentTypes.LORE, new LoreComponent(lore));
        stack.set(DataComponentTypes.CUSTOM_MODEL_DATA, new CustomModelDataComponent(kind.model));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponentTypes.RARITY, Rarity.EPIC);
        return stack;
    }

    /** Which warp this is, or null if it is not one. */
    public static Kind kindOf(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.isOf(Items.ECHO_SHARD)) {
            return null;
        }
        NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        for (Kind kind : Kind.values()) {
            if (data.contains(kind.mark)) {
                return kind;
            }
        }
        return data.contains(OLD_MARK) ? Kind.DEATH : null;
    }

    public static boolean isWarp(ItemStack stack) {
        return kindOf(stack) != null;
    }

    /** The warp a shop offer's item id stands for, or null. */
    public static Kind fromShopId(String id) {
        String s = id == null ? "" : id.trim();
        for (Kind kind : Kind.values()) {
            if (kind.shopId().equals(s)) {
                return kind;
            }
        }
        return null;
    }

    public static int count(PlayerEntity player, Kind kind) {
        PlayerInventory inv = player.getInventory();
        int total = 0;
        for (int i = 0; i < inv.size(); i++) {
            if (kindOf(inv.getStack(i)) == kind) {
                total += inv.getStack(i).getCount();
            }
        }
        return total;
    }

    /** Uses up one of a kind of warp; false if the player has none. */
    public static boolean takeOne(PlayerEntity player, Kind kind) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            if (kindOf(inv.getStack(i)) == kind) {
                inv.getStack(i).decrement(1);
                inv.markDirty();
                return true;
            }
        }
        return false;
    }

    /** Uses one Psycho Death to go to a saved death point. */
    public static boolean toDeath(ServerPlayerEntity player, Deaths.Point point) {
        MinecraftServer server = player.getServer();
        ServerWorld world = server == null || point == null ? null : server.getWorld(point.dimension());
        if (world == null) {
            player.sendMessage(Text.literal("That death point cannot be reached any more.").formatted(Formatting.RED), false);
            return false;
        }
        // Beside the grave if Universal Graves has one for this death (it is not always on the
        // exact spot), else beside the place of death; never on top of it.
        BlockPos grave = Graves.graveNear(player, point.dimension(), point.pos());
        Graves.Landing land = Graves.beside(world, grave != null ? grave : point.pos(), player.getYaw());
        if (!go(player, Kind.DEATH, world, land.pos().x, land.pos().y, land.pos().z, land.yaw(), land.pitch())) {
            return false;
        }
        protect(player);
        player.sendMessage(Text.literal((grave != null ? "Warped to your grave." : "Warped to where you died.") + " You cannot be hurt for 5 seconds.").formatted(Formatting.RED), false);
        return true;
    }

    /** Where the player's home is: their saved spawn, as long as the bed or anchor is still usable. Null if there is none. */
    public static TeleportTarget home(ServerPlayerEntity player) {
        if (player.getSpawnPointPosition() == null || player.getServer() == null
                || player.getServer().getWorld(player.getSpawnPointDimension()) == null) {
            return null;
        }
        // "alive" keeps a respawn anchor from losing a charge.
        TeleportTarget target = player.getRespawnTarget(true, TeleportTarget.NO_OP);
        return target.missingRespawnBlock() ? null : target;
    }

    /** Uses one Psycho Home to go to the player's saved spawn. */
    public static boolean toHome(ServerPlayerEntity player) {
        if (player.getSpawnPointPosition() == null) {
            player.sendMessage(Text.literal("You have no home yet. Sleep in a bed (or use a respawn anchor) to save one.").formatted(Formatting.RED), false);
            return false;
        }
        TeleportTarget target = home(player);
        if (target == null) {
            player.sendMessage(Text.literal("Your home bed or respawn anchor is missing or blocked, so there is nowhere to warp to.").formatted(Formatting.RED), false);
            return false;
        }
        if (!go(player, Kind.HOME, target.world(), target.pos().x, target.pos().y, target.pos().z, target.yaw(), 0)) {
            return false;
        }
        player.sendMessage(Text.literal("Warped home.").formatted(Formatting.AQUA), false);
        return true;
    }

    private static boolean go(ServerPlayerEntity player, Kind kind, ServerWorld world, double x, double y, double z, float yaw, float pitch) {
        if (!takeOne(player, kind)) {
            player.sendMessage(Text.literal("You need a " + kind.title + " to do that.").formatted(Formatting.RED), false);
            return false;
        }
        move(player, world, x, y, z, yaw, pitch);
        return true;
    }

    /** Moves a player somewhere with the warp's puff and sound at both ends. Uses nothing up. */
    public static void move(ServerPlayerEntity player, ServerWorld world, double x, double y, double z, float yaw, float pitch) {
        ServerWorld from = player.getServerWorld();
        from.spawnParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 1, player.getZ(), 60, 0.4, 0.8, 0.4, 0.2);
        from.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1.0f, 1.0f);
        player.stopRiding();
        player.teleport(world, x, y, z, yaw, pitch);
        player.fallDistance = 0;
        world.spawnParticles(ParticleTypes.REVERSE_PORTAL, x, y + 1, z, 60, 0.4, 0.8, 0.4, 0.05);
        world.playSound(null, x, y, z, SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1.0f, 1.2f);
    }

    /** Makes the player safe from harm for the next five seconds. */
    public static void protect(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        if (server != null) {
            safeUntil.put(player.getUuid(), server.getTicks() + SAFE_TICKS);
        }
    }

    /** Ends a player's safe time early. */
    public static void unprotect(ServerPlayerEntity player) {
        safeUntil.remove(player.getUuid());
    }

    /** Whether the player is still inside the safe time after a Psycho Death or answering a summon. */
    public static boolean isSafe(ServerPlayerEntity player) {
        Integer until = safeUntil.get(player.getUuid());
        MinecraftServer server = player.getServer();
        if (until == null || server == null) {
            return false;
        }
        if (server.getTicks() >= until) {
            safeUntil.remove(player.getUuid());
            return false;
        }
        return true;
    }
}
