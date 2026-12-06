package zavi.livingarmor.vessel;

import io.github.manasmods.manascore.network.api.util.Changeable;
import io.github.manasmods.tensura.registry.attribute.TensuraAttributes;
import io.github.manasmods.tensura.storage.ep.IExistence;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import zavi.livingarmor.Config;
import zavi.livingarmor.Gear;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Armor Vessel: a Living Armor's worn armor is its body.
 *
 * The pieces stay ordinary items in the ordinary armor slots, so the
 * game's own rules already give their protection, enchantments and wear.
 * On top of that, twice a second, for every Living Armor:
 *
 * - its spirit adds a share of what the worn pieces give (more at later
 *   stages; a nearly broken piece counts half);
 * - a young spirit is slowed by the weight it carries;
 * - every missing piece makes blows land harder;
 * - with no piece at all its core is exposed: blows land much harder, and
 *   at the first two stages its spiritual health seeps away (down to a
 *   sliver, never to death by itself). Later stages can move about as a
 *   bare spirit, lightly and quickly.
 *
 * Which stage a player is, and whether its core is bare, is also kept as
 * empty marks on the player's armor attribute. That attribute is sent to
 * every game that can see the player, which is how those games know to
 * draw a suit of armor with nobody inside.
 */
public final class Vessel {
    private static final ResourceLocation ARMOR = LivingArmor.id("vessel_armor"), TOUGHNESS = LivingArmor.id("vessel_toughness"),
            SPEED = LivingArmor.id("vessel_speed"), BARE = LivingArmor.id("vessel_bare");
    private static final String GRACE = "graceUntil", GIVEN = "starterGiven";
    private static final Set<UUID> MARKED = new HashSet<>();

    private Vessel() {}

    public static ResourceLocation mark(Stage stage) {
        return LivingArmor.id("stage_" + stage.id);
    }

    /** What a body of armor amounts to. */
    public record State(int pieces, double armor, double toughness, double effective) {
        public int missing() {
            return 4 - pieces;
        }

        public boolean exposed() {
            return pieces == 0;
        }
    }

    public static State of(LivingEntity entity) {
        int pieces = 0;
        double armor = 0, toughness = 0, effective = 0;
        double wornOut = Config.get().wornOutBelowPercent / 100.0;
        for (EquipmentSlot slot : Gear.ARMOR) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.isEmpty() || !Gear.fits(stack, slot)) {
                continue;
            }
            pieces++;
            double share = Gear.condition(stack) < wornOut ? 0.5 : 1.0;
            armor += Gear.armor(stack, slot);
            toughness += Gear.toughness(stack, slot);
            effective += share;
        }
        return new State(pieces, armor, toughness, pieces == 0 ? 0 : effective / pieces);
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Stage stage = T.stage(player);
            if (stage == null) {
                if (MARKED.remove(player.getUUID())) {
                    clear(player);
                }
                continue;
            }
            MARKED.add(player.getUUID());
            apply(player, stage, server.getTickCount() % 20 == 0);
        }
    }

    /** Puts a Living Armor's vessel numbers on it; public so tests can run it on a stand-in player. */
    public static void apply(Player player, Stage stage, boolean second) {
        Config.StageNumbers n = stage.numbers();
        State state = of(player);
        set(player, Attributes.ARMOR, ARMOR, state.armor() * state.effective() * n.attunePercent / 100.0, AttributeModifier.Operation.ADD_VALUE);
        set(player, Attributes.ARMOR_TOUGHNESS, TOUGHNESS, state.toughness() * state.effective() * n.attunePercent / 100.0, AttributeModifier.Operation.ADD_VALUE);
        boolean roams = state.exposed() && stage.atLeast(Stage.LORD);
        double speed = roams ? 0.3 : -Math.min(0.6, state.armor() * n.weightPercent / 100.0 * zavi.livingarmor.legion.Bonus.weight(player));
        set(player, Attributes.MOVEMENT_SPEED, SPEED, speed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        AttributeInstance marks = player.getAttribute(Attributes.ARMOR);
        if (marks != null) {
            for (Stage other : Stage.ALL) {
                if (other != stage) {
                    marks.removeModifier(mark(other));
                }
            }
            if (marks.getModifier(mark(stage)) == null) {
                marks.addTransientModifier(new AttributeModifier(mark(stage), 0, AttributeModifier.Operation.ADD_VALUE));
            }
            boolean bare = marks.getModifier(BARE) != null;
            if (state.exposed() && !bare) {
                marks.addTransientModifier(new AttributeModifier(BARE, 0, AttributeModifier.Operation.ADD_VALUE));
            } else if (!state.exposed() && bare) {
                marks.removeModifier(BARE);
            }
        }
        if (second && !state.exposed() && !player.isSpectator() && player.isAlive()) {
            // a housed spirit gathers itself: a share of its greatest magicules back each second
            T.give(player, T.maxMagicule(player) * Config.get().magiculeBackPercent / 100.0);
        }
        if (!second || !state.exposed() || player.isSpectator() || player.isCreative()) {
            return;
        }
        if (roams) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, true, false, false));
        }
        if (n.exposedDrainPercent > 0 && player.level().getGameTime() >= T.memory(player).getLong(GRACE)) {
            IExistence existence = T.existence(player);
            double most = player.getAttributeValue(TensuraAttributes.MAX_SPIRITUAL_HEALTH);
            double left = Math.max(Math.min(1.0, existence.getSpiritualHealth()), existence.getSpiritualHealth() - most * n.exposedDrainPercent / 100.0);
            if (left < existence.getSpiritualHealth()) {
                existence.setSpiritualHealth(left);
                existence.markDirty();
            }
        }
        if (player.tickCount % 60 < 20) {
            player.displayClientMessage(Component.translatable("psycho_living_armor.vessel.exposed").withStyle(ChatFormatting.RED), true);
        }
    }

    private static void set(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id, double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier has = instance.getModifier(id);
        if (Math.abs(amount) < 1.0e-6) {
            if (has != null) {
                instance.removeModifier(id);
            }
            return;
        }
        if (has == null || Math.abs(has.amount() - amount) > 1.0e-6) {
            instance.removeModifier(id);
            instance.addTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    public static void clear(LivingEntity entity) {
        for (Holder<Attribute> attribute : List.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS, Attributes.MOVEMENT_SPEED)) {
            AttributeInstance instance = entity.getAttribute(attribute);
            if (instance == null) {
                continue;
            }
            instance.removeModifier(ARMOR);
            instance.removeModifier(TOUGHNESS);
            instance.removeModifier(SPEED);
            instance.removeModifier(BARE);
            for (Stage stage : Stage.ALL) {
                instance.removeModifier(mark(stage));
            }
        }
    }

    /** How much harder a blow lands on this body for what is missing of it: 1 for a whole suit. */
    public static double frailty(LivingEntity entity, Stage stage) {
        State state = of(entity);
        if (state.exposed()) {
            return stage.numbers().exposedDamage;
        }
        return 1.0 + state.missing() * Config.get().missingPieceDamagePercent / 100.0;
    }

    /** A blow on a Living Armor that is walking about in its own body. */
    public static void hurt(LivingEntity entity, Changeable<Float> amount) {
        Stage stage = T.stage(entity);
        if (stage == null || amount.get() == null || amount.get() <= 0) {
            return;
        }
        amount.set((float) (amount.get() * frailty(entity, stage)));
    }

    /** A blow that would wear a worn piece: a spirit that has grown into its vessel sometimes spares it. */
    public static void wear(LivingEntity entity, EquipmentSlot slot, Changeable<Integer> amount) {
        if (!slot.isArmor() || amount.get() == null || amount.get() <= 0) {
            return;
        }
        Stage stage = T.stage(entity);
        if (stage == null) {
            return;
        }
        if (entity.getRandom().nextDouble() * 100.0 < stage.numbers().durabilitySavedPercent) {
            amount.set(0);
        }
    }

    /** A player has just become this stage. A newly made Living Armor with nothing on is given a first body. */
    public static void arrived(ServerPlayer player, Stage stage) {
        if (stage != Stage.LIVING) {
            return;
        }
        CompoundTag memory = T.memory(player);
        if (memory.getBoolean(GIVEN)) {
            return;
        }
        memory.putBoolean(GIVEN, true);
        memory.putLong("starterAt", player.level().getGameTime());
        T.remembered(player);
        dress(player);
    }

    /** Back from death. A spirit without armor is spared the seeping for a while; a first-stage one may be given a body again. */
    public static void respawned(ServerPlayer player, Stage stage) {
        CompoundTag memory = T.memory(player);
        long now = player.level().getGameTime();
        memory.putLong(GRACE, now + (long) (Config.get().exposedGraceSeconds * 20));
        double again = Config.get().starterArmorAgainMinutes;
        if (stage == Stage.LIVING && again > 0 && of(player).exposed() && !carriesArmor(player)
                && now - memory.getLong("starterAt") >= (long) (again * 1200)) {
            memory.putLong("starterAt", now);
            dress(player);
        }
        T.remembered(player);
    }

    private static boolean carriesArmor(Player player) {
        for (ItemStack stack : player.getInventory().items) {
            for (EquipmentSlot slot : Gear.ARMOR) {
                if (Gear.fits(stack, slot)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void dress(Player player) {
        for (String id : Config.get().starterArmor) {
            ResourceLocation location = ResourceLocation.tryParse(id);
            if (location == null || !BuiltInRegistries.ITEM.containsKey(location)) {
                continue;
            }
            Item item = BuiltInRegistries.ITEM.get(location);
            ItemStack stack = new ItemStack(item);
            EquipmentSlot slot = zavi.livingarmor.Gear.slotOf(stack);
            if (slot.isArmor() && player.getItemBySlot(slot).isEmpty()) {
                player.setItemSlot(slot, stack);
            }
        }
    }
}
