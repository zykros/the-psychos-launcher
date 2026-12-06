package zavi.livingarmor.link;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Stats;

/**
 * Server to player, twice a second while a wearing lasts: everything the
 * worn armor's own display shows (both lives, both magicules, the last
 * blow, foes about, its arts), and the little the wearer's shows.
 */
public record WornState(int role, int wearer, String other, boolean construct, float wearerHealth, float wearerMost, float wearerMagicule, float wearerMostMagicule,
                        float armorHealth, float armorMost, float armorMagicule, float armorMostMagicule, float blow, float taken, int blowAge, int foes,
                        float barrier, int guard, int[] cooling, float share, float protection) implements CustomPacketPayload {
    public static final int GONE = 0, ARMOR = 1, WEARER = 2;
    public static final WornState NONE = new WornState(GONE, -1, "", false, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, new int[4], 0, 0);
    public static final Type<WornState> TYPE = new Type<>(LivingArmor.id("worn"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WornState> CODEC = StreamCodec.of((buf, s) -> {
        buf.writeByte(s.role);
        if (s.role == GONE) {
            return;
        }
        buf.writeVarInt(s.wearer);
        buf.writeUtf(s.other, 64);
        buf.writeBoolean(s.construct);
        for (float f : new float[]{s.wearerHealth, s.wearerMost, s.wearerMagicule, s.wearerMostMagicule, s.armorHealth, s.armorMost, s.armorMagicule, s.armorMostMagicule,
                s.blow, s.taken, s.barrier, s.share, s.protection}) {
            buf.writeFloat(f);
        }
        buf.writeVarInt(s.blowAge);
        buf.writeVarInt(s.foes);
        buf.writeVarInt(s.guard);
        for (int i = 0; i < 4; i++) {
            buf.writeVarInt(s.cooling[i]);
        }
    }, buf -> {
        int role = buf.readByte();
        if (role == GONE) {
            return NONE;
        }
        int wearer = buf.readVarInt();
        String other = buf.readUtf(64);
        boolean construct = buf.readBoolean();
        float[] f = new float[13];
        for (int i = 0; i < f.length; i++) {
            f[i] = buf.readFloat();
        }
        int blowAge = buf.readVarInt(), foes = buf.readVarInt(), guard = buf.readVarInt();
        int[] cooling = new int[4];
        for (int i = 0; i < 4; i++) {
            cooling[i] = buf.readVarInt();
        }
        return new WornState(role, wearer, other, construct, f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7], f[8], f[9], blowAge, foes, f[10], guard, cooling, f[11], f[12]);
    });

    @Override
    public Type<WornState> type() {
        return TYPE;
    }

    static WornState of(Link link, int role) {
        LivingEntity wearer = link.wearer;
        long now = wearer.level().getGameTime();
        float armorHealth, armorMost, armorMagicule, armorMostMagicule;
        String other;
        if (link.armor != null) {
            armorHealth = link.armor.getHealth();
            armorMost = link.armor.getMaxHealth();
            armorMagicule = (float) T.magicule(link.armor);
            armorMostMagicule = (float) T.maxMagicule(link.armor);
            other = (role == ARMOR ? wearer.getDisplayName() : link.armor.getDisplayName()).getString();
        } else {
            Stats stats = Stats.of(link.construct, null);
            armorHealth = (float) link.construct.health;
            armorMost = (float) stats.health();
            armorMagicule = (float) link.construct.reserve;
            armorMostMagicule = (float) stats.reserve();
            other = Legion.name(link.construct).getString();
        }
        int[] cooling = new int[4];
        for (int i = 0; i < 4; i++) {
            cooling[i] = (int) Math.max(0, link.ready[i] - now);
        }
        if (other.length() > 60) {
            other = other.substring(0, 60);
        }
        return new WornState(role, wearer.getId(), other, link.armor == null, wearer.getHealth(), wearer.getMaxHealth(), (float) T.magicule(wearer), (float) T.maxMagicule(wearer),
                armorHealth, armorMost, armorMagicule, armorMostMagicule, link.lastBlow, link.lastTaken, link.lastBlowAt == 0 ? 9999 : (int) Math.min(9999, now - link.lastBlowAt),
                Links.foes(link).size(), now < link.barrierUntil ? (float) link.barrier : 0, (int) Math.max(0, link.guardUntil - now), cooling,
                (float) Links.share(link, now), (float) Links.protection(link));
    }
}
