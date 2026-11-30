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
import net.minecraft.util.math.GlobalPos;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Psycho Warp: bought in the shop, used once. It takes its owner to
 * another player or back to where they last died (their grave), and keeps
 * them from harm for a few seconds after they arrive.
 */
public final class Warp {
    private static final String MARK = "psycho_warp";
    public static final int MODEL = 7702;
    /** The id a shop offer uses for the warp (it is not a kind of item the game knows). */
    public static final String SHOP_ID = "psychotokens:psycho_warp";
    public static final int SAFE_TICKS = 60; // three seconds

    /** Who is safe from harm, and until which server tick. */
    private static final Map<UUID, Integer> safeUntil = new ConcurrentHashMap<>();

    private Warp() {}

    public static ItemStack create(int count) {
        ItemStack stack = new ItemStack(Items.ECHO_SHARD, Math.max(1, Math.min(64, count)));
        NbtCompound tag = new NbtCompound();
        tag.putBoolean(MARK, true);
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(tag));
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Psycho Warp").styled(s -> s.withColor(Formatting.LIGHT_PURPLE).withBold(true).withItalic(false)));
        stack.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                Text.literal("Teleports you to a player or to your grave.").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)),
                Text.literal("You cannot be hurt for 3 seconds after arriving.").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)),
                Text.literal("Right-click to choose where. Used up when you go.").styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)))));
        stack.set(DataComponentTypes.CUSTOM_MODEL_DATA, new CustomModelDataComponent(MODEL));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponentTypes.RARITY, Rarity.EPIC);
        return stack;
    }

    public static boolean isWarp(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.isOf(Items.ECHO_SHARD)) {
            return false;
        }
        NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
        return data != null && data.contains(MARK);
    }

    public static int count(PlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        int total = 0;
        for (int i = 0; i < inv.size(); i++) {
            if (isWarp(inv.getStack(i))) {
                total += inv.getStack(i).getCount();
            }
        }
        return total;
    }

    private static boolean takeOne(PlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            if (isWarp(inv.getStack(i))) {
                inv.getStack(i).decrement(1);
                inv.markDirty();
                return true;
            }
        }
        return false;
    }

    /** Where the player last died, if the game remembers and that world exists. */
    public static Optional<GlobalPos> grave(ServerPlayerEntity player) {
        Optional<GlobalPos> pos = player.getLastDeathPos();
        MinecraftServer server = player.getServer();
        if (pos.isEmpty() || server == null || server.getWorld(pos.get().dimension()) == null) {
            return Optional.empty();
        }
        return pos;
    }

    /** Uses one warp to go to another player. */
    public static boolean toPlayer(ServerPlayerEntity player, ServerPlayerEntity target) {
        if (target == null || target == player || target.isRemoved() || target.isSpectator()) {
            player.sendMessage(Text.literal("That player is not there to warp to any more.").formatted(Formatting.RED), false);
            return false;
        }
        if (!go(player, target.getServerWorld(), target.getX(), target.getY(), target.getZ())) {
            return false;
        }
        player.sendMessage(Text.literal("Warped to ").formatted(Formatting.LIGHT_PURPLE).append(target.getDisplayName())
                .append(Text.literal(". You cannot be hurt for 3 seconds.").formatted(Formatting.LIGHT_PURPLE)), false);
        target.sendMessage(Text.literal("✦ ").formatted(Formatting.LIGHT_PURPLE).append(player.getDisplayName())
                .append(Text.literal(" warped to you.").formatted(Formatting.LIGHT_PURPLE)), false);
        return true;
    }

    /** Uses one warp to go back to where the player last died. */
    public static boolean toGrave(ServerPlayerEntity player) {
        Optional<GlobalPos> pos = grave(player);
        if (pos.isEmpty()) {
            player.sendMessage(Text.literal("You have not died, so there is no grave to warp to.").formatted(Formatting.RED), false);
            return false;
        }
        BlockPos p = pos.get().pos();
        ServerWorld world = player.getServer().getWorld(pos.get().dimension());
        if (!go(player, world, p.getX() + 0.5, p.getY() + 0.1, p.getZ() + 0.5)) {
            return false;
        }
        player.sendMessage(Text.literal("Warped to where you last died. You cannot be hurt for 3 seconds.").formatted(Formatting.LIGHT_PURPLE), false);
        return true;
    }

    private static boolean go(ServerPlayerEntity player, ServerWorld world, double x, double y, double z) {
        if (!takeOne(player)) {
            player.sendMessage(Text.literal("You need a Psycho Warp to do that.").formatted(Formatting.RED), false);
            return false;
        }
        ServerWorld from = player.getServerWorld();
        from.spawnParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 1, player.getZ(), 60, 0.4, 0.8, 0.4, 0.2);
        from.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1.0f, 1.0f);
        player.stopRiding();
        player.teleport(world, x, y, z, player.getYaw(), player.getPitch());
        player.fallDistance = 0;
        protect(player);
        world.spawnParticles(ParticleTypes.REVERSE_PORTAL, x, y + 1, z, 60, 0.4, 0.8, 0.4, 0.05);
        world.playSound(null, x, y, z, SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1.0f, 1.2f);
        return true;
    }

    /** Makes the player safe from harm for the next three seconds. */
    public static void protect(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        if (server != null) {
            safeUntil.put(player.getUuid(), server.getTicks() + SAFE_TICKS);
        }
    }

    /** Whether the player is still inside the safe time after a warp. */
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
