package zavi.psychotokens;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.component.type.WritableBookContentComponent;
import net.minecraft.component.type.WrittenBookContentComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Rarity;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The Psycho Death Note: a joke on whoever buys it. It is a real book that
 * opens to be written in, and its description promises what the one in the
 * story does: write a name and that person dies. What happens instead, the
 * moment anything is written in it, happens to the writer (except, one
 * time in ten, when the name is a player who is online: then it works). A swarm of tiny
 * Psychos closes in and pins them to the spot, then a giant one swoops
 * down, opens its mouth and eats them.
 *
 * The book is a book and quill with a hidden mark, so players need nothing
 * installed to write in it; the Psychos are display entities, as the
 * portal's head is.
 */
public final class DeathNote {
    private static final String MARK = "psycho_death_note";
    public static final String SHOP_ID = "psychotokens:psycho_death_note";
    public static final int MODEL = 7707;

    // When things happen, in ticks from the moment a name is written.
    public static final int SWARM_TICKS = 60;      // the little ones have closed in
    public static final int GIANT_ARRIVES = 70;    // the big one appears overhead
    public static final int MOUTH_OPENS = 95;
    public static final int EATEN = 115;           // the writer dies
    public static final int OVER = 150;            // everything is gone
    public static final int BABIES = 30;
    private static final float BABY_SIZE = 0.55f, GIANT_SIZE = 5f;
    private static final int[] BABY_FACES = {Warp.Kind.DEATH.model, Warp.Kind.HOME.model, Warp.Kind.PORTAL.model, Warp.Kind.SUMMON.model};
    private static final Vector3f RED = new Vector3f(0.9f, 0.1f, 0.15f);

    /** One writer getting what they asked for. */
    private static final class Scene {
        final ServerPlayerEntity player;
        final ServerWorld world;
        final Vec3d anchor;
        final float yaw;
        final String name;
        /** Who wrote the name. The same as the player, unless the note really worked on somebody else. */
        final ServerPlayerEntity writer;
        final List<Entity> babies = new ArrayList<>();
        Entity giant;
        int giantModel;
        int tick;
        boolean eaten;

        Scene(ServerPlayerEntity player, ServerPlayerEntity writer, String name) {
            this.player = player;
            this.writer = writer;
            this.world = player.getServerWorld();
            this.anchor = player.getPos();
            this.yaw = player.getYaw();
            this.name = name;
        }
    }

    private static final List<Scene> scenes = new ArrayList<>();

    private DeathNote() {}

    public static ItemStack create(int count) {
        ItemStack stack = new ItemStack(Items.WRITABLE_BOOK, Math.max(1, Math.min(16, count)));
        NbtCompound tag = new NbtCompound();
        tag.putBoolean(MARK, true);
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(tag));
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Psycho Death Note").styled(s -> s.withColor(Formatting.DARK_RED).withBold(true).withItalic(false)));
        List<Text> lore = new ArrayList<>();
        for (String line : new String[] {
                "The human whose name is written in this note shall die.",
                "Open it, write a name, and close it.",
                "Death comes within 40 seconds.",
                "It cannot be taken back."}) {
            lore.add(Text.literal(line).styled(s -> s.withColor(Formatting.GRAY).withItalic(true)));
        }
        lore.add(Text.literal("Right-click to open. One name per note.").styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)));
        stack.set(DataComponentTypes.LORE, new LoreComponent(lore));
        stack.set(DataComponentTypes.CUSTOM_MODEL_DATA, new CustomModelDataComponent(MODEL));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponentTypes.RARITY, Rarity.EPIC);
        stack.set(DataComponentTypes.MAX_STACK_SIZE, 1);
        return stack;
    }

    /** A Death Note, written in or not (signing one turns it into a written book; it is still one). */
    public static boolean isNote(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.isOf(Items.WRITABLE_BOOK) || stack.isOf(Items.WRITTEN_BOOK))) {
            return false;
        }
        NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
        return data != null && data.contains(MARK);
    }

    /** What has been written in a note: its first line of writing, tidied, or null if it is still blank. */
    public static String written(ItemStack stack) {
        List<String> pages = new ArrayList<>();
        WritableBookContentComponent open = stack.get(DataComponentTypes.WRITABLE_BOOK_CONTENT);
        if (open != null) {
            open.pages().forEach(page -> pages.add(page.raw()));
        }
        WrittenBookContentComponent signed = stack.get(DataComponentTypes.WRITTEN_BOOK_CONTENT);
        if (signed != null) {
            pages.add(signed.title().raw());
            signed.pages().forEach(page -> pages.add(page.raw().getString()));
        }
        for (String page : pages) {
            for (String line : page.split("\\R")) {
                String clean = line.replaceAll("[\\p{Cntrl}§]", "").trim();
                if (!clean.isEmpty()) {
                    return clean.length() > 32 ? clean.substring(0, 32) : clean;
                }
            }
        }
        return null;
    }

    /** Looks through a player's things for a note that has been written in, and springs it. */
    public static boolean check(ServerPlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack stack = inv.getStack(i);
            if (isNote(stack)) {
                String name = written(stack);
                if (name != null) {
                    inv.setStack(i, ItemStack.EMPTY);
                    inv.markDirty();
                    List<ServerPlayerEntity> online = player.getServer() == null ? List.of() : player.getServer().getPlayerManager().getPlayerList();
                    start(victim(player, name, online, player.getRandom().nextDouble(), PsychoTokens.config().deathNoteKillChance), player, name);
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isHappeningTo(ServerPlayerEntity player) {
        return scenes.stream().anyMatch(s -> s.player == player);
    }

    /** For the tests: how far along it is (ticks), how many little ones there are, and whether the big one has come. */
    public static int tickOf(ServerPlayerEntity player) {
        return scenes.stream().filter(s -> s.player == player).mapToInt(s -> s.tick).findFirst().orElse(-1);
    }

    public static int babiesAround(ServerPlayerEntity player) {
        return scenes.stream().filter(s -> s.player == player).mapToInt(s -> (int) s.babies.stream().filter(b -> !b.isRemoved()).count()).findFirst().orElse(0);
    }

    public static Entity giantOver(ServerPlayerEntity player) {
        for (Scene s : scenes) {
            if (s.player == player) {
                return s.giant;
            }
        }
        return null;
    }

    /** For the tests: every display entity of the scene around a player. */
    public static List<Entity> entitiesOf(ServerPlayerEntity player) {
        List<Entity> out = new ArrayList<>();
        for (Scene s : scenes) {
            if (s.player == player) {
                out.addAll(s.babies);
                if (s.giant != null) {
                    out.add(s.giant);
                }
            }
        }
        return out;
    }

    public static boolean ate(ServerPlayerEntity player) {
        return scenes.stream().anyMatch(s -> s.player == player && s.eaten);
    }

    /**
     * Who the note falls on. Nearly always the writer: that is the joke.
     * But now and then (the chance in the settings, one in ten to start
     * with) it does what it says, if the name written is that of a player
     * who is online: then it falls on them.
     */
    public static ServerPlayerEntity victim(ServerPlayerEntity writer, String name, java.util.Collection<ServerPlayerEntity> online, double roll, double chance) {
        if (roll < chance) {
            for (ServerPlayerEntity other : online) {
                if (other != writer && other.getGameProfile().getName().equalsIgnoreCase(name.trim())
                        && other.isAlive() && !other.isSpectator() && !isHappeningTo(other)) {
                    return other;
                }
            }
        }
        return writer;
    }

    /** The name is written: it begins, for whoever it falls on. */
    public static void start(ServerPlayerEntity player, ServerPlayerEntity writer, String name) {
        if (isHappeningTo(player)) {
            return;
        }
        player.stopRiding();
        player.closeHandledScreen();
        Scene scene = new Scene(player, writer, name);
        scenes.add(scene);
        writer.sendMessage(Text.literal("You wrote \"" + name + "\" in the Death Note.").formatted(Formatting.DARK_RED), false);
        sound(scene, SoundEvents.BLOCK_BELL_RESONATE, 1.0f, 0.6f);
    }

    /** The usual way: it falls on the writer. */
    public static void start(ServerPlayerEntity player, String name) {
        start(player, player, name);
    }

    /** For the tests: who wrote the name in the note now falling on this player, or null. */
    public static ServerPlayerEntity writerFor(ServerPlayerEntity player) {
        for (Scene s : scenes) {
            if (s.player == player) {
                return s.writer;
            }
        }
        return null;
    }

    public static void tick(MinecraftServer server) {
        if (server.getTicks() % 5 == 0) {
            for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
                if (!isHappeningTo(player)) {
                    check(player);
                }
            }
        }
        for (Iterator<Scene> it = scenes.iterator(); it.hasNext(); ) {
            Scene scene = it.next();
            if (!advance(server, scene)) {
                clear(scene, true);
                it.remove();
            }
        }
    }

    /** One tick of a scene. False when it is over. */
    private static boolean advance(MinecraftServer server, Scene s) {
        ServerPlayerEntity p = s.player;
        if (p.isRemoved() || p.getWorld() != s.world || (!s.eaten && !p.isAlive())) {
            return false; // they left, or something else got them first
        }
        int t = s.tick++;
        if (!s.eaten) {
            hold(s);
        }

        // The little ones pop in, two a tick, and circle inwards.
        if (t < BABIES / 2) {
            for (int i = 0; i < 2 && s.babies.size() < BABIES; i++) {
                int n = s.babies.size();
                int model = BABY_FACES[n % BABY_FACES.length];
                s.babies.add(Portals.display(s.world, EntityType.ITEM_DISPLAY, babyPos(s, n, t), nbt -> {
                    nbt.put("item", Portals.face(s.world, model));
                    nbt.putString("item_display", "fixed");
                    nbt.putString("billboard", "center");
                    nbt.putInt("teleport_duration", 2);
                    nbt.put("transformation", Portals.scale(BABY_SIZE));
                }));
            }
            if (t % 3 == 0) {
                sound(s, SoundEvents.ENTITY_ITEM_PICKUP, 0.7f, 0.6f + s.world.getRandom().nextFloat() * 0.8f);
            }
        }
        if (!s.eaten) {
            for (int n = 0; n < s.babies.size(); n++) {
                Vec3d at = babyPos(s, n, t);
                s.babies.get(n).setPosition(at.x, at.y, at.z);
            }
        }
        boolean worked = s.writer != p; // the rare time the note does what it says
        if (t == 20) {
            if (worked) {
                String by = s.writer.getGameProfile().getName();
                s.writer.sendMessage(Text.literal("...and the Death Note obeys.").formatted(Formatting.DARK_RED), false);
                p.sendMessage(Text.literal(by + " wrote your name in the Psycho Death Note.").formatted(Formatting.DARK_RED), false);
                p.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal(by + " wrote it").formatted(Formatting.GRAY)));
                p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal("Your name is in the Death Note").formatted(Formatting.DARK_RED)));
            } else {
                p.sendMessage(Text.literal("...but the note belongs to the Psychos.").formatted(Formatting.DARK_RED), false);
                p.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal("You should not have written in it").formatted(Formatting.GRAY)));
                p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal("The Psychos are coming").formatted(Formatting.DARK_RED)));
            }
        }
        if (t > 15 && t < GIANT_ARRIVES && t % 12 == 0) {
            sound(s, SoundEvents.ENTITY_VEX_AMBIENT, 0.8f, 1.6f);
        }

        // The big one: in from the front, mouth opening as it comes.
        if (t == GIANT_ARRIVES) {
            s.giantModel = Warp.Kind.PORTAL.model;
            s.giant = Portals.display(s.world, EntityType.ITEM_DISPLAY, giantPos(s, t), nbt -> {
                nbt.put("item", Portals.face(s.world, s.giantModel));
                nbt.putString("item_display", "fixed");
                nbt.putString("billboard", "vertical");
                nbt.putInt("teleport_duration", 2);
                nbt.put("transformation", Portals.scale(GIANT_SIZE));
            });
            sound(s, SoundEvents.ENTITY_WARDEN_ROAR, 1.0f, 0.7f);
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, OVER - t, 0, false, false));
        }
        if (s.giant != null && !s.giant.isRemoved() && t > GIANT_ARRIVES) {
            Vec3d at = giantPos(s, t);
            s.giant.setPosition(at.x, at.y, at.z);
            int model = t >= MOUTH_OPENS && t < EATEN + 4 ? Portals.OPEN_MOUTH_MODEL : Warp.Kind.PORTAL.model;
            if (model != s.giantModel) {
                s.giantModel = model;
                NbtCompound nbt = s.giant.writeNbt(new NbtCompound());
                nbt.put("item", Portals.face(s.world, model));
                s.giant.readNbt(nbt);
                sound(s, model == Portals.OPEN_MOUTH_MODEL ? SoundEvents.BLOCK_END_PORTAL_FRAME_FILL : SoundEvents.ENTITY_PLAYER_BURP, 1.0f, 0.6f);
            }
        }
        if (t >= MOUTH_OPENS && t < EATEN && t % 5 == 0) {
            sound(s, SoundEvents.ENTITY_GENERIC_EAT, 1.0f, 0.5f);
        }

        if (t == EATEN) {
            s.eaten = true;
            for (Entity baby : s.babies) { // the little ones scatter
                puff(s.world, baby.getPos());
                Portals.remove(baby);
            }
            s.babies.clear();
            server.getPlayerManager().broadcast(worked
                    ? Text.literal("☠ ").formatted(Formatting.DARK_RED).append(s.writer.getDisplayName())
                            .append(Text.literal(" wrote \"" + s.name + "\" in the Psycho Death Note. It worked: ").formatted(Formatting.DARK_RED))
                            .append(p.getDisplayName()).append(Text.literal(" was eaten by a giant Psycho.").formatted(Formatting.DARK_RED))
                    : Text.literal("☠ ").formatted(Formatting.DARK_RED).append(p.getDisplayName())
                            .append(Text.literal(" wrote \"" + s.name + "\" in the Psycho Death Note, and was eaten by a giant Psycho.").formatted(Formatting.DARK_RED)), false);
            p.removeStatusEffect(StatusEffects.SLOWNESS);
            Warp.unprotect(p); // nothing saves them
            p.kill();
        }
        if (t >= OVER) {
            if (s.giant != null) {
                puff(s.world, s.giant.getPos());
            }
            return false;
        }
        return true;
    }

    /** Pins the writer where they stood. */
    private static void hold(Scene s) {
        ServerPlayerEntity p = s.player;
        if (s.tick % 20 == 1) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 255, false, false));
        }
        if (p.hasVehicle()) {
            p.stopRiding();
        }
        if (p.getPos().squaredDistanceTo(s.anchor) > 0.01) {
            p.setVelocity(Vec3d.ZERO);
            p.velocityModified = true;
            p.requestTeleport(s.anchor.x, s.anchor.y, s.anchor.z);
        }
        p.fallDistance = 0;
    }

    /** Where a little one is: three rings at knee, chest and head height, turning, closing from far out to arm's length. */
    private static Vec3d babyPos(Scene s, int n, int t) {
        double closing = Math.min(1.0, t / (double) SWARM_TICKS);
        double radius = 5.5 - 4.4 * closing * closing * (3 - 2 * closing) + (n % 2) * 0.35; // eases in, and two depths so they crowd
        double angle = n * (Math.PI * 2 / BABIES) * 3 + t * 0.07 * (n % 3 == 1 ? -1 : 1);
        // When the big one comes they duck below eye level, so the writer can watch it arrive.
        double ducking = Math.max(0, Math.min(1.0, (t - GIANT_ARRIVES + 8) / 10.0));
        double height = 0.35 + (n % 3) * (0.7 - 0.45 * ducking) + Math.sin(t * 0.3 + n) * 0.08;
        return s.anchor.add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
    }

    /** Where the big one is: from in front of the writer, a little above, down onto them, chin to the ground. */
    private static Vec3d giantPos(Scene s, int t) {
        double coming = Math.max(0, Math.min(1.0, (t - GIANT_ARRIVES) / (double) (EATEN - GIANT_ARRIVES)));
        double left = 1 - coming * coming; // slow at first, then down fast
        double ahead = 10 * left, up = GIANT_SIZE / 2 + 3 * left; // low enough to be seen coming without looking up
        double rad = Math.toRadians(s.yaw);
        return s.anchor.add(-Math.sin(rad) * ahead, up, Math.cos(rad) * ahead);
    }

    private static void sound(Scene s, SoundEvent sound, float volume, float pitch) {
        s.world.playSound(null, s.anchor.x, s.anchor.y, s.anchor.z, sound, SoundCategory.PLAYERS, volume, pitch);
    }

    /** A small red puff where something vanishes. (Dust only: see Beams.) */
    private static void puff(ServerWorld world, Vec3d at) {
        world.spawnParticles(new DustParticleEffect(RED, 1.2f), at.x, at.y, at.z, 6, 0.2, 0.2, 0.2, 0);
    }

    private static void clear(Scene s, boolean release) {
        for (Entity baby : s.babies) {
            Portals.remove(baby);
        }
        s.babies.clear();
        Portals.remove(s.giant);
        s.giant = null;
        if (release && !s.player.isRemoved()) {
            s.player.removeStatusEffect(StatusEffects.SLOWNESS);
            s.player.removeStatusEffect(StatusEffects.DARKNESS);
        }
    }

    /** Ends every scene at once (the server is stopping, or a test is tidying up). */
    public static void stopAll(MinecraftServer server) {
        for (Scene s : scenes) {
            clear(s, true);
        }
        scenes.clear();
    }
}
