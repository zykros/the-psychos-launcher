package zavi.livingarmor.net;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.legion.Legion;

/**
 * What a player's game and the server say to each other. A game only
 * ever asks: it names slots, constructs and choices, and the server
 * decides (see Legion, Orders, Links).
 */
public final class Net {
    private Net() {}

    /** Player to server: raise a construct from these six inventory slots (helmet, chestplate, leggings, boots, weapon, off hand; -1 for none). */
    public record Raise(int[] slots) implements CustomPacketPayload {
        public static final Type<Raise> TYPE = new Type<>(LivingArmor.id("raise"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Raise> CODEC = StreamCodec.of((buf, r) -> {
            for (int i = 0; i < 6; i++) {
                buf.writeVarInt(i < r.slots.length ? r.slots[i] + 1 : 0);
            }
        }, buf -> {
            int[] slots = new int[6];
            for (int i = 0; i < 6; i++) {
                slots[i] = buf.readVarInt() - 1;
            }
            return new Raise(slots);
        });

        @Override
        public Type<Raise> type() {
            return TYPE;
        }
    }

    /** Player to server: an order for these constructs (none named: all), with what was pointed at. */
    public record Order(java.util.List<java.util.UUID> ids, int command, int entity, long spot, int number) implements CustomPacketPayload {
        public static final Type<Order> TYPE = new Type<>(LivingArmor.id("order"));
        public static final long NOWHERE = Long.MIN_VALUE;
        public static final StreamCodec<RegistryFriendlyByteBuf, Order> CODEC = StreamCodec.of((buf, o) -> {
            buf.writeVarInt(Math.min(o.ids.size(), 128));
            for (int i = 0; i < o.ids.size() && i < 128; i++) {
                buf.writeUUID(o.ids.get(i));
            }
            buf.writeVarInt(o.command);
            buf.writeVarInt(o.entity + 1);
            buf.writeLong(o.spot);
            buf.writeVarInt(o.number);
        }, buf -> {
            int count = buf.readVarInt();
            if (count < 0 || count > 128) {
                throw new io.netty.handler.codec.DecoderException("too many constructs named");
            }
            java.util.List<java.util.UUID> ids = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) {
                ids.add(buf.readUUID());
            }
            return new Order(ids, buf.readVarInt(), buf.readVarInt() - 1, buf.readLong(), buf.readVarInt());
        });

        @Override
        public Type<Order> type() {
            return TYPE;
        }
    }

    /** Player to server: a name for a construct ("squad" 0) or for a squad. */
    public record Name(java.util.UUID id, int squad, String name) implements CustomPacketPayload {
        public static final Type<Name> TYPE = new Type<>(LivingArmor.id("name"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Name> CODEC = StreamCodec.of((buf, n) -> {
            buf.writeUUID(n.id);
            buf.writeVarInt(n.squad);
            buf.writeUtf(n.name, 64);
        }, buf -> new Name(buf.readUUID(), buf.readVarInt(), buf.readUtf(64)));

        @Override
        public Type<Name> type() {
            return TYPE;
        }
    }

    /** Player to server: a legion screen is open (send me my legion every second) or has shut. */
    public record Watch(boolean open) implements CustomPacketPayload {
        public static final Type<Watch> TYPE = new Type<>(LivingArmor.id("watch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Watch> CODEC = StreamCodec.of((buf, w) -> buf.writeBoolean(w.open), buf -> new Watch(buf.readBoolean()));

        @Override
        public Type<Watch> type() {
            return TYPE;
        }
    }

    /** Player to server: I offer myself as armor to that player. */
    public record Ask(int entity) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(LivingArmor.id("ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.of((buf, a) -> buf.writeVarInt(a.entity), buf -> new Ask(buf.readVarInt()));

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    /** Player to server: while worn, one of my arts (see Links); from a wearer, only "take it off". */
    public record Act(int art) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(LivingArmor.id("act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.of((buf, a) -> buf.writeVarInt(a.art), buf -> new Act(buf.readVarInt()));

        @Override
        public Type<Act> type() {
            return TYPE;
        }
    }

    /** Player to server: work on a construct (see Workshop): repair the piece in a place, put the stack of a pack slot in a place, or mend its body. */
    public record Forge(java.util.UUID id, int action, int place, int slot) implements CustomPacketPayload {
        public static final Type<Forge> TYPE = new Type<>(LivingArmor.id("forge"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Forge> CODEC = StreamCodec.of((buf, f) -> {
            buf.writeUUID(f.id);
            buf.writeVarInt(f.action);
            buf.writeVarInt(f.place + 1);
            buf.writeVarInt(f.slot + 1);
        }, buf -> new Forge(buf.readUUID(), buf.readVarInt(), buf.readVarInt() - 1, buf.readVarInt() - 1));

        @Override
        public Type<Forge> type() {
            return TYPE;
        }
    }

    /** Server to player: open one of the mod's screens (a skill was pressed in a Tensura slot). */
    public record Open(int screen) implements CustomPacketPayload {
        public static final int RAISE = 0, ORDERS = 1, LEGION = 2, ASCEND = 3;
        public static final Type<Open> TYPE = new Type<>(LivingArmor.id("open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.of((buf, o) -> buf.writeVarInt(o.screen), buf -> new Open(buf.readVarInt()));

        @Override
        public Type<Open> type() {
            return TYPE;
        }
    }

    /** Player to server: "I choose this Ultimate Skill" (0 Hephaestus, 1 Aegis). The server checks that the choice is open. */
    public record Ascend(int which) implements CustomPacketPayload {
        public static final Type<Ascend> TYPE = new Type<>(LivingArmor.id("ascend"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ascend> CODEC = StreamCodec.of((buf, o) -> buf.writeVarInt(o.which), buf -> new Ascend(buf.readVarInt()));

        @Override
        public Type<Ascend> type() {
            return TYPE;
        }
    }

    /** Who has a legion screen open. */
    public static final java.util.Set<java.util.UUID> WATCHING = new java.util.HashSet<>();

    /** Tells a player's game how their legion stands, if it is looking. */
    public static void legion(net.minecraft.world.entity.LivingEntity owner, boolean always) {
        if (owner instanceof ServerPlayer player && (always || WATCHING.contains(player.getUUID()))) {
            send(player, Sync.of(player));
        }
    }

    /** Server to player, on joining: the server's settings, so the screens reckon with the same numbers. */
    public record Settings(String json) implements CustomPacketPayload {
        public static final Type<Settings> TYPE = new Type<>(LivingArmor.id("settings"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Settings> CODEC = StreamCodec.of((buf, s) -> buf.writeUtf(s.json, 262144), buf -> new Settings(buf.readUtf(262144)));

        @Override
        public Type<Settings> type() {
            return TYPE;
        }
    }

    /** Sends to a player whose game has the mod; says nothing to one that does not (or to a stand-in in a test). */
    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, payload.type())) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Settings.TYPE, Settings.CODEC);
        PayloadTypeRegistry.playS2C().register(Sync.TYPE, Sync.CODEC);
        PayloadTypeRegistry.playS2C().register(Open.TYPE, Open.CODEC);
        PayloadTypeRegistry.playC2S().register(Order.TYPE, Order.CODEC);
        PayloadTypeRegistry.playC2S().register(Ascend.TYPE, Ascend.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ascend.TYPE, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            String why = zavi.livingarmor.skill.Ultimates.choose(player, payload.which() == 1 ? zavi.livingarmor.skill.Ultimates.AEGIS : zavi.livingarmor.skill.Ultimates.HEPHAESTUS);
            if (why != null) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("psycho_living_armor.ascend.cannot." + why)
                        .withStyle(net.minecraft.ChatFormatting.RED), false);
            }
        }));
        PayloadTypeRegistry.playC2S().register(Name.TYPE, Name.CODEC);
        PayloadTypeRegistry.playC2S().register(Watch.TYPE, Watch.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Order.TYPE, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            zavi.livingarmor.legion.Orders.Command command = zavi.livingarmor.legion.Orders.Command.of(payload.command());
            if (command == null) {
                return;
            }
            net.minecraft.world.entity.Entity target = payload.entity() < 0 ? null : player.level().getEntity(payload.entity());
            // what is pointed at must be somewhere the player could be pointing
            if (target != null && target.distanceToSqr(player) > 96 * 96) {
                target = null;
            }
            net.minecraft.core.BlockPos spot = payload.spot() == Order.NOWHERE ? null : net.minecraft.core.BlockPos.of(payload.spot());
            if (spot != null && (!player.level().isLoaded(spot) || spot.distSqr(player.blockPosition()) > 96 * 96)) {
                spot = null;
            }
            zavi.livingarmor.legion.Orders.Answer answer = zavi.livingarmor.legion.Orders.give(player, payload.ids(), command, target, spot, payload.number());
            if (command == zavi.livingarmor.legion.Orders.Command.FORMATION && answer.obeyed() > 0) {
                int formation = zavi.livingarmor.legion.Formations.number(Legion.state(context.server()).formation(player.getUUID()));
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("psycho_living_armor.formation.now",
                        net.minecraft.network.chat.Component.translatable("psycho_living_armor.formation." + formation)), true);
            } else {
                player.displayClientMessage(answer.say(command), true);
            }
            legion(player, true);
        }));
        ServerPlayNetworking.registerGlobalReceiver(Name.TYPE, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            if (payload.squad() > 0) {
                zavi.livingarmor.legion.Orders.nameSquad(player, payload.squad(), payload.name());
            } else {
                zavi.livingarmor.legion.Orders.rename(player, payload.id(), payload.name());
            }
            legion(player, true);
        }));
        ServerPlayNetworking.registerGlobalReceiver(Watch.TYPE, (payload, context) -> context.server().execute(() -> {
            if (payload.open()) {
                WATCHING.add(context.player().getUUID());
                legion(context.player(), true);
            } else {
                WATCHING.remove(context.player().getUUID());
            }
        }));
        PayloadTypeRegistry.playS2C().register(zavi.livingarmor.link.WornState.TYPE, zavi.livingarmor.link.WornState.CODEC);
        PayloadTypeRegistry.playC2S().register(Ask.TYPE, Ask.CODEC);
        PayloadTypeRegistry.playC2S().register(Act.TYPE, Act.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            net.minecraft.world.entity.Entity target = player.level().getEntity(payload.entity());
            String why = zavi.livingarmor.link.Links.ask(player, target);
            player.displayClientMessage(why == null ? net.minecraft.network.chat.Component.translatable("psycho_living_armor.worn.asked", target.getDisplayName())
                    : net.minecraft.network.chat.Component.translatable("psycho_living_armor.worn.cannot." + why), true);
        }));
        ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            if (payload.art() == zavi.livingarmor.link.Links.LEAVE && zavi.livingarmor.link.Links.takeOff(player, zavi.livingarmor.link.Links.End.WEARER_LEFT)) {
                return;
            }
            String why = zavi.livingarmor.link.Links.act(player, payload.art());
            if (why != null && !why.equals("not_worn")) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("psycho_living_armor.worn.cannot." + why), true);
            }
        }));
        PayloadTypeRegistry.playC2S().register(Forge.TYPE, Forge.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Forge.TYPE, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            String why = zavi.livingarmor.legion.Workshop.forge(player, payload.id(), payload.action(), payload.place(), payload.slot());
            player.displayClientMessage(why == null ? net.minecraft.network.chat.Component.translatable("psycho_living_armor.forge.done." + payload.action())
                    : net.minecraft.network.chat.Component.translatable("psycho_living_armor.forge.cannot." + why).withStyle(net.minecraft.ChatFormatting.RED), true);
            legion(player, true);
        }));
        PayloadTypeRegistry.playC2S().register(Raise.TYPE, Raise.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Raise.TYPE, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            Legion.Raised answer = Legion.raise(player, payload.slots());
            player.displayClientMessage(answer.say(), true);
            legion(player, true);
        }));
    }
}
