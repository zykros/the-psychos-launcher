package zavi.livingarmor.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.LegionState;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.legion.Stats;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server to player: their whole legion as it stands, for the screens. Sent while a screen is open and after each order. */
public record Sync(int stage, int serving, int most, float used, float capacity, float upkeep, int formation, int formations, Map<Integer, String> squads,
                   List<Entry> entries) implements CustomPacketPayload {
    public static final Type<Sync> TYPE = new Type<>(LivingArmor.id("legion"));

    /** One construct, as its owner's game is told of it. */
    public record Entry(UUID id, String name, int life, int move, int stance, int role, int squad, boolean held, float health, float maxHealth, float reserve,
                        float maxReserve, ItemStack[] gear, float ep, float cost, float upkeep, long kills, float proficiency, int rank, int entityId, int x,
                        int y, int z, String dimension, String target, int wakeIn, String wearer, boolean hears, String spell, long served, float intercepted,
                        float blow, float armor, float invested) {
        public Construct.Life lifeOf() {
            return Construct.Life.values()[Math.min(life, Construct.Life.values().length - 1)];
        }

        public Construct.Move moveOf() {
            return Construct.Move.values()[Math.min(move, Construct.Move.values().length - 1)];
        }

        public Construct.Stance stanceOf() {
            return Construct.Stance.values()[Math.min(stance, Construct.Stance.values().length - 1)];
        }

        public Construct.Role roleOf() {
            return Construct.Role.values()[Math.min(role, Construct.Role.values().length - 1)];
        }
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.of(Sync::write, Sync::read);

    private static void write(RegistryFriendlyByteBuf buf, Sync s) {
        buf.writeVarInt(s.stage);
        buf.writeVarInt(s.serving);
        buf.writeVarInt(s.most);
        buf.writeFloat(s.used);
        buf.writeFloat(s.capacity);
        buf.writeFloat(s.upkeep);
        buf.writeVarInt(s.formation);
        buf.writeVarInt(s.formations);
        buf.writeVarInt(s.squads.size());
        s.squads.forEach((number, name) -> {
            buf.writeVarInt(number);
            buf.writeUtf(name, 64);
        });
        buf.writeVarInt(s.entries.size());
        for (Entry e : s.entries) {
            buf.writeUUID(e.id);
            buf.writeUtf(e.name, 64);
            buf.writeByte(e.life);
            buf.writeByte(e.move);
            buf.writeByte(e.stance);
            buf.writeByte(e.role);
            buf.writeByte(e.squad);
            buf.writeBoolean(e.held);
            buf.writeFloat(e.health);
            buf.writeFloat(e.maxHealth);
            buf.writeFloat(e.reserve);
            buf.writeFloat(e.maxReserve);
            for (int i = 0; i < 6; i++) {
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, e.gear[i]);
            }
            buf.writeFloat(e.ep);
            buf.writeFloat(e.cost);
            buf.writeFloat(e.upkeep);
            buf.writeVarLong(e.kills);
            buf.writeFloat(e.proficiency);
            buf.writeByte(e.rank);
            buf.writeVarInt(e.entityId + 1);
            buf.writeInt(e.x);
            buf.writeInt(e.y);
            buf.writeInt(e.z);
            buf.writeUtf(e.dimension, 128);
            buf.writeUtf(e.target, 96);
            buf.writeVarInt(e.wakeIn);
            buf.writeUtf(e.wearer, 64);
            buf.writeBoolean(e.hears);
            buf.writeUtf(e.spell, 64);
            buf.writeVarLong(e.served);
            buf.writeFloat(e.intercepted);
            buf.writeFloat(e.blow);
            buf.writeFloat(e.armor);
            buf.writeFloat(e.invested);
        }
    }

    private static Sync read(RegistryFriendlyByteBuf buf) {
        int stage = buf.readVarInt(), serving = buf.readVarInt(), most = buf.readVarInt();
        float used = buf.readFloat(), capacity = buf.readFloat(), upkeep = buf.readFloat();
        int formation = buf.readVarInt(), formations = buf.readVarInt();
        Map<Integer, String> squads = new LinkedHashMap<>();
        int names = buf.readVarInt();
        for (int i = 0; i < names && i < 16; i++) {
            squads.put(buf.readVarInt(), buf.readUtf(64));
        }
        int count = buf.readVarInt();
        List<Entry> entries = new ArrayList<>();
        for (int n = 0; n < count && n < 512; n++) {
            UUID id = buf.readUUID();
            String name = buf.readUtf(64);
            int life = buf.readByte(), move = buf.readByte(), stance = buf.readByte(), role = buf.readByte(), squad = buf.readByte();
            boolean held = buf.readBoolean();
            float health = buf.readFloat(), maxHealth = buf.readFloat(), reserve = buf.readFloat(), maxReserve = buf.readFloat();
            ItemStack[] gear = new ItemStack[6];
            for (int i = 0; i < 6; i++) {
                gear[i] = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
            }
            entries.add(new Entry(id, name, life, move, stance, role, squad, held, health, maxHealth, reserve, maxReserve, gear, buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readVarLong(), buf.readFloat(), buf.readByte(), buf.readVarInt() - 1, buf.readInt(), buf.readInt(), buf.readInt(),
                    buf.readUtf(128), buf.readUtf(96), buf.readVarInt(), buf.readUtf(64), buf.readBoolean(), buf.readUtf(64), buf.readVarLong(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat()));
        }
        return new Sync(stage, serving, most, used, capacity, upkeep, formation, formations, squads, entries);
    }

    @Override
    public Type<Sync> type() {
        return TYPE;
    }

    /** The legion of a player as it stands now. */
    public static Sync of(LivingEntity owner) {
        MinecraftServer server = owner.getServer();
        Stage stage = T.stage(owner);
        LegionState state = Legion.state(server);
        List<Entry> entries = new ArrayList<>();
        Stage reckon = stage == null ? Stage.LIVING : stage;
        float upkeep = 0;
        long now = owner.level().getGameTime();
        for (Construct c : state.of(owner.getUUID())) {
            ConstructEntity body = Legion.body(c.id);
            if (body != null) {
                body.store();
            }
            Stats s = Stats.of(c, reckon);
            String target = "";
            if (body != null && body.getTarget() != null) {
                target = body.getTarget().getName().getString();
            }
            String wearer = "";
            if (c.wearer != null) {
                ServerPlayer worn = server.getPlayerList().getPlayer(c.wearer);
                wearer = worn == null ? "?" : worn.getGameProfile().getName();
            }
            ItemStack[] gear = new ItemStack[6];
            for (int i = 0; i < 6; i++) {
                gear[i] = c.gear[i].copy();
            }
            float costs = (float) (zavi.livingarmor.legion.Economy.upkeep(T.maxMagicule(owner), reckon.numbers().capacity, s) * zavi.livingarmor.legion.Bonus.upkeep(owner, s));
            if (c.life != Construct.Life.DORMANT) {
                upkeep += costs;
            }
            entries.add(new Entry(c.id, c.name, c.life.ordinal(), c.move.ordinal(), c.stance.ordinal(), c.role.ordinal(), c.squad, c.held,
                    (float) (c.health < 0 ? s.health() : c.health), (float) s.health(), (float) c.reserve, (float) s.reserve(), gear, (float) s.ep(), (float) s.capacity(),
                    costs, c.kills, (float) c.proficiency, c.rank(), body == null ? -1 : body.getId(), (int) Math.floor(c.x), (int) Math.floor(c.y),
                    (int) Math.floor(c.z), c.dimension.location().toString(), target, c.wakeAt == 0 ? 0 : (int) Math.max(1, (c.wakeAt - now + 19) / 20), wearer,
                    stage != null && Orders.hears(owner, stage, c), c.spell, c.served, (float) c.intercepted, (float) s.blow(), (float) s.armor(), (float) c.invested));
        }
        int formation = zavi.livingarmor.legion.Formations.number(state.formation(owner.getUUID()));
        return new Sync(reckon.ordinal(), Legion.serving(server, owner.getUUID()), stage == null ? 0 : Legion.most(owner, stage),
                (float) Legion.used(server, owner.getUUID(), reckon), stage == null ? 0 : (float) Legion.capacity(owner, stage), upkeep, formation,
                stage == null ? 0 : zavi.livingarmor.legion.Formations.unlocked(stage), new LinkedHashMap<>(state.squads(owner.getUUID())), entries);
    }
}
