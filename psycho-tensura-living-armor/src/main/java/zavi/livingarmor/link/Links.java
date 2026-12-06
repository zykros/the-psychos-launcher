package zavi.livingarmor.link;

import io.github.manasmods.manascore.network.api.util.Changeable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Config;
import zavi.livingarmor.Gear;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Stats;
import zavi.livingarmor.legion.Targeting;
import zavi.livingarmor.net.Net;
import zavi.livingarmor.race.Deeds;
import zavi.livingarmor.vessel.Vessel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who is worn by whom.
 *
 * A Living Armor asks a player; the player answers yes or no; on yes the
 * armor becomes a layer on them. The armor player is then, to the game, a
 * spectator whose view is fixed on the wearer: that keeps its body out of
 * the world (nothing can strike or push it), keeps both inventories
 * exactly as they were, and makes the game's own "sneak to leave" the way
 * out. A construct is worn the same way, except that its body simply
 * leaves the world for the while.
 *
 * What the wearer gets is not armor points. A share of every blow is
 * taken off before it lands and falls on the armor instead (its health,
 * its magicules, the wear of its pieces); what is left of the blow is
 * lessened by a capped percentage reckoned from the armor's protection.
 *
 * One armor a wearer, whichever kind.
 */
public final class Links {
    private Links() {}

    /** Why a wearing ended. */
    public enum End { LEFT, WEARER_LEFT, ORDERED, DIED, WEARER_DIED, GONE, NO_MAGICULES, BROKEN, DIMENSION, DISPELLED }

    /** The four arts of a worn Living Armor. */
    public static final int BARRIER = 0, TRANSFER = 1, GUARD = 2, WARN = 3, LEAVE = 4;

    private static final String MODE_TAG = "psycho_living_armor_worn_";
    private static final Map<UUID, Link> BY_WEARER = new HashMap<>(), BY_ARMOR = new HashMap<>();
    /** An asking that has not been answered, by whom was asked. */
    private record Offer(UUID armor, UUID construct, long until) {}
    private static final Map<UUID, Offer> OFFERS = new HashMap<>();
    /** Armors that fell off broken, and the game time they may be worn again. */
    private static final Map<UUID, Long> RESTING = new HashMap<>();

    public static ResourceLocation mark(Stage stage) {
        return LivingArmor.id("worn_" + stage.id);
    }

    public static final ResourceLocation CONSTRUCT_MARK = LivingArmor.id("worn_construct"), BARRIER_MARK = LivingArmor.id("worn_barrier");

    public static Link of(LivingEntity wearer) {
        return wearer == null ? null : BY_WEARER.get(wearer.getUUID());
    }

    /** The wearing of this armor player or construct. */
    public static Link ofArmor(UUID armor) {
        return BY_ARMOR.get(armor);
    }

    /** Whoever wears this Living Armor or one of its constructs: none of its legion may strike them. */
    public static boolean wears(UUID owner, LivingEntity who) {
        Link link = of(who);
        return link != null && link.owner().equals(owner);
    }

    /** The wearer of this armor player, or null. */
    public static LivingEntity wearerOf(UUID armor) {
        Link link = BY_ARMOR.get(armor);
        return link == null || link.armor == null ? null : link.wearer;
    }

    public static List<Link> all() {
        return new ArrayList<>(BY_WEARER.values());
    }

    // ---- asking and answering ----

    /** Why this armor could not be worn by that creature right now; null if it could. */
    public static String cannot(ServerPlayer armor, LivingEntity wearer) {
        Stage stage = T.stage(armor);
        if (stage == null) {
            return "not_armor";
        }
        if (wearer == null || wearer == armor) {
            return "nobody";
        }
        if (!armor.isAlive() || !wearer.isAlive() || wearer.isRemoved()) {
            return "dead";
        }
        if (BY_ARMOR.containsKey(armor.getUUID())) {
            return "you_worn";
        }
        if (BY_WEARER.containsKey(armor.getUUID())) {
            return "you_wear";
        }
        if (armor.isSpectator()) {
            return "spectator";
        }
        if (wearer.isSpectator() || BY_ARMOR.containsKey(wearer.getUUID())) {
            return "they_worn";
        }
        if (BY_WEARER.containsKey(wearer.getUUID())) {
            return "taken";
        }
        Long rested = RESTING.get(armor.getUUID());
        if (rested != null && armor.level().getGameTime() < rested) {
            return "resting";
        }
        if (Vessel.of(armor).exposed()) {
            return "no_body";
        }
        double range = Config.get().worn.range;
        if (wearer.level() != armor.level() || wearer.distanceToSqr(armor) > range * range) {
            return "far";
        }
        if (!T.canPay(armor, T.share(armor, stage.numbers().attachUpkeepPercent) * 5)) {
            return "no_magicules";
        }
        return null;
    }

    /** A Living Armor offers itself to a player. Null if the offer was made, else why not. */
    public static String ask(ServerPlayer armor, Entity target) {
        if (!(target instanceof ServerPlayer player)) {
            return T.isArmor(armor) ? "not_player" : "not_armor";
        }
        String why = cannot(armor, player);
        if (why != null) {
            return why;
        }
        offer(player, new Offer(armor.getUUID(), null, until(player)), Component.translatable("psycho_living_armor.worn.asks", armor.getDisplayName()));
        return null;
    }

    /** A construct is offered to someone as armor. Null if the offer was made, else why not. */
    public static String offer(LivingEntity owner, Construct c, Entity target) {
        if (!(target instanceof ServerPlayer player)) {
            return "not_player";
        }
        String why = cannot(c, player);
        if (why != null) {
            return why;
        }
        offer(player, new Offer(owner.getUUID(), c.id, until(player)), Component.translatable("psycho_living_armor.worn.asks_construct", owner.getDisplayName(), Legion.name(c)));
        return null;
    }

    private static long until(ServerPlayer player) {
        return player.level().getGameTime() + (long) (Config.get().worn.offerSeconds * 20);
    }

    private static void offer(ServerPlayer asked, Offer offer, Component what) {
        OFFERS.put(asked.getUUID(), offer);
        MutableComponent yes = Component.translatable("psycho_living_armor.worn.yes").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/livingarmor yes")));
        MutableComponent no = Component.translatable("psycho_living_armor.worn.no").withStyle(s -> s.withColor(ChatFormatting.RED).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/livingarmor no")));
        asked.sendSystemMessage(Component.empty().append(what.copy().withStyle(ChatFormatting.AQUA)).append(" ").append(yes).append(" ").append(no));
        asked.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 0.7f);
    }

    /** Why this construct could not be worn by that creature right now; null if it could. */
    public static String cannot(Construct c, LivingEntity wearer) {
        if (wearer == null || !wearer.isAlive() || wearer.isRemoved()) {
            return "nobody";
        }
        if (c.life == Construct.Life.DORMANT) {
            return "dormant";
        }
        if (c.life == Construct.Life.ATTACHED) {
            return "attached";
        }
        if (wearer.getUUID().equals(c.owner)) {
            return "nobody";
        }
        if (wearer.isSpectator() || BY_ARMOR.containsKey(wearer.getUUID())) {
            return "they_worn";
        }
        if (BY_WEARER.containsKey(wearer.getUUID())) {
            return "taken";
        }
        ConstructEntity body = Legion.body(c.id);
        double reach = Config.get().worn.constructReach;
        if (body == null || body.level() != wearer.level() || body.distanceToSqr(wearer) > reach * reach) {
            return "far";
        }
        if (c.reserve < 1) {
            return "no_magicules";
        }
        return null;
    }

    /** The asked answers. False if nothing was being asked of them (any more). */
    public static boolean answer(ServerPlayer asked, boolean yes) {
        Offer offer = OFFERS.remove(asked.getUUID());
        if (offer == null || asked.level().getGameTime() > offer.until) {
            return false;
        }
        MinecraftServer server = asked.getServer();
        ServerPlayer asker = server.getPlayerList().getPlayer(offer.armor);
        if (asker == null && Legion.STAND_INS.get(offer.armor) instanceof ServerPlayer standIn) {
            asker = standIn;   // a test's player, which is in no list
        }
        if (!yes) {
            if (asker != null) {
                asker.displayClientMessage(Component.translatable("psycho_living_armor.worn.refused", asked.getDisplayName()).withStyle(ChatFormatting.YELLOW), false);
            }
            return true;
        }
        String why;
        if (offer.construct == null) {
            why = asker == null ? "nobody" : attach(asker, asked);
        } else {
            Construct c = Legion.state(server).get(offer.construct);
            why = c == null || !c.owner.equals(offer.armor) ? "nobody" : attach(server, c, asked);
        }
        if (why != null) {
            Component say = Component.translatable("psycho_living_armor.worn.cannot." + why).withStyle(ChatFormatting.YELLOW);
            asked.displayClientMessage(say, false);
            if (asker != null) {
                asker.displayClientMessage(say, false);
            }
        }
        return true;
    }

    // ---- putting on ----

    /** Puts the armor on the wearer, consent already given (or a test's stand-in). Null if done, else why not. */
    public static String attach(ServerPlayer armor, LivingEntity wearer) {
        String why = cannot(armor, wearer);
        if (why != null) {
            return why;
        }
        Stage stage = T.stage(armor);
        Link link = new Link(wearer, armor, null);
        link.before = armor.gameMode.getGameModeForPlayer();
        clearModeTag(armor);
        armor.addTag(MODE_TAG + link.before.getName());
        armor.stopRiding();
        armor.ejectPassengers();
        armor.setGameMode(GameType.SPECTATOR);
        armor.setCamera(wearer);
        BY_WEARER.put(wearer.getUUID(), link);
        BY_ARMOR.put(armor.getUUID(), link);
        mark(wearer, mark(stage), true);
        armor.displayClientMessage(Component.translatable("psycho_living_armor.worn.on_you_are", wearer.getDisplayName()).withStyle(ChatFormatting.AQUA), false);
        if (wearer instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable("psycho_living_armor.worn.on_you_wear", armor.getDisplayName()).withStyle(ChatFormatting.AQUA), false);
        }
        wearer.level().playSound(null, wearer.blockPosition(), zavi.livingarmor.Sounds.of("possess"), SoundSource.PLAYERS, 1f, 0.8f);
        tell(link);
        return null;
    }

    /** Puts a construct on the wearer, consent already given. Null if done, else why not. */
    public static String attach(MinecraftServer server, Construct c, LivingEntity wearer) {
        String why = cannot(c, wearer);
        if (why != null) {
            return why;
        }
        ConstructEntity body = Legion.body(c.id);
        if (body != null) {
            body.store();
            body.withdraw();
        }
        Link link = new Link(wearer, null, c);
        c.life = Construct.Life.ATTACHED;
        c.wearer = wearer.getUUID();
        c.focus = null;
        BY_WEARER.put(wearer.getUUID(), link);
        BY_ARMOR.put(c.id, link);
        mark(wearer, CONSTRUCT_MARK, true);
        Legion.state(server).setDirty();
        if (wearer instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable("psycho_living_armor.worn.on_you_wear", Legion.name(c)).withStyle(ChatFormatting.AQUA), false);
        }
        wearer.level().playSound(null, wearer.blockPosition(), zavi.livingarmor.Sounds.of("possess"), SoundSource.PLAYERS, 0.8f, 1.25f);
        tell(link);
        Net.legion(server.getPlayerList().getPlayer(c.owner), false);
        return null;
    }

    private static void mark(LivingEntity wearer, ResourceLocation id, boolean on) {
        AttributeInstance marks = wearer.getAttribute(Attributes.ARMOR);
        if (marks == null) {
            return;
        }
        if (on && marks.getModifier(id) == null) {
            marks.addTransientModifier(new AttributeModifier(id, 0, AttributeModifier.Operation.ADD_VALUE));
        } else if (!on && marks.getModifier(id) != null) {
            marks.removeModifier(id);
        }
    }

    private static void unmark(LivingEntity wearer) {
        for (Stage stage : Stage.ALL) {
            mark(wearer, mark(stage), false);
        }
        mark(wearer, CONSTRUCT_MARK, false);
        mark(wearer, BARRIER_MARK, false);
    }

    // ---- taking off ----

    /** Ends the wearing a construct is in, if it is in one. */
    public static void endFor(MinecraftServer server, Construct c, End end) {
        Link link = BY_ARMOR.get(c.id);
        if (link != null) {
            end(link, end);
        } else if (c.life == Construct.Life.ATTACHED) {
            c.life = Construct.Life.ACTIVE;
            c.wearer = null;
        }
    }

    /** The wearer takes off whatever they wear. */
    public static boolean takeOff(LivingEntity wearer, End end) {
        Link link = of(wearer);
        if (link == null) {
            return false;
        }
        end(link, end);
        return true;
    }

    public static void end(Link link, End end) {
        if (BY_WEARER.get(link.wearer.getUUID()) != link) {
            return;
        }
        BY_WEARER.remove(link.wearer.getUUID());
        BY_ARMOR.remove(link.id());
        LivingEntity wearer = link.wearer;
        unmark(wearer);
        if (wearer.level() == link.level && !wearer.isRemoved()) {
            link.x = wearer.getX();
            link.y = wearer.getY();
            link.z = wearer.getZ();
        }
        Component why = Component.translatable("psycho_living_armor.worn.end." + end.name().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.YELLOW);
        MinecraftServer server = link.level.getServer();
        if (link.armor != null) {
            ServerPlayer armor = link.armor;
            if (armor.getCamera() != armor) {
                armor.setCamera(armor);
            }
            // it steps out where its wearer stood
            if (armor.level() == link.level) {
                armor.teleportTo(link.x, link.y, link.z);
            }
            if (armor.gameMode.getGameModeForPlayer() == GameType.SPECTATOR) {
                armor.setGameMode(link.before);
            }
            clearModeTag(armor);
            armor.setDeltaMovement(Vec3.ZERO);
            armor.fallDistance = 0;
            if (end == End.BROKEN) {
                RESTING.put(armor.getUUID(), link.level.getGameTime() + (long) (Config.get().worn.brokenRestSeconds * 20));
            }
            armor.displayClientMessage(why, false);
            Net.send(armor, WornState.NONE);
        } else {
            Construct c = link.construct;
            c.wearer = null;
            c.dimension = link.level.dimension();
            c.x = link.x;
            c.y = link.y;
            c.z = link.z;
            ServerPlayer owner = server == null ? null : server.getPlayerList().getPlayer(c.owner);
            if (end == End.DIED || c.health <= 0) {
                // it gave everything: it and all it wore are no more
                Legion.state(server).remove(c.id);
                if (owner != null) {
                    owner.sendSystemMessage(Component.translatable("psycho_living_armor.fell", Legion.name(c)).withStyle(ChatFormatting.RED));
                }
                link.level.playSound(null, wearer.blockPosition(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 1f, 0.6f);
            } else {
                c.life = Construct.Life.ACTIVE;
                LivingEntity master = owner != null ? owner : Legion.STAND_INS.get(c.owner);
                Stage stage = master == null ? null : T.stage(master);
                if (stage != null && link.level instanceof ServerLevel level && level.isLoaded(net.minecraft.core.BlockPos.containing(c.x, c.y, c.z))) {
                    Legion.embody(level, c, Legion.beside(level, new Vec3(c.x, c.y, c.z), level.getRandom()), stage);
                }
                if (owner != null) {
                    owner.displayClientMessage(Component.translatable("psycho_living_armor.worn.construct_back", Legion.name(c), why), false);
                }
            }
            if (server != null) {
                Legion.state(server).setDirty();
            }
            Net.legion(owner, false);
        }
        if (wearer instanceof ServerPlayer player) {
            player.displayClientMessage(why, false);
            Net.send(player, WornState.NONE);
        }
        if (!wearer.isRemoved()) {
            wearer.level().playSound(null, wearer.blockPosition(), zavi.livingarmor.Sounds.of("release"), SoundSource.PLAYERS, 1f, 1f);
        }
    }

    private static void clearModeTag(ServerPlayer player) {
        for (String tag : new ArrayList<>(player.getTags())) {
            if (tag.startsWith(MODE_TAG)) {
                player.removeTag(tag);
            }
        }
    }

    /** A player who was worn when the server last saw them (it stopped, or broke) is given back the game mode they had. */
    public static void joined(ServerPlayer player) {
        if (BY_ARMOR.containsKey(player.getUUID())) {
            return;
        }
        for (String tag : new ArrayList<>(player.getTags())) {
            if (tag.startsWith(MODE_TAG)) {
                GameType mode = GameType.byName(tag.substring(MODE_TAG.length()), null);
                if (mode != null && player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR) {
                    player.setGameMode(mode);
                }
                player.removeTag(tag);
            }
        }
    }

    /** A player is leaving the server: whatever they wear or are worn as ends first, and so do their constructs' wearings. */
    public static void left(ServerPlayer player) {
        OFFERS.remove(player.getUUID());
        Link worn = BY_ARMOR.get(player.getUUID());
        if (worn != null) {
            end(worn, End.GONE);
        }
        Link wears = BY_WEARER.get(player.getUUID());
        if (wears != null) {
            end(wears, End.WEARER_LEFT);
        }
        for (Link link : all()) {
            if (link.construct != null && link.construct.owner.equals(player.getUUID())) {
                end(link, End.GONE);
            }
        }
    }

    public static void died(LivingEntity entity) {
        Link wears = BY_WEARER.get(entity.getUUID());
        if (wears != null) {
            end(wears, End.WEARER_DIED);
        }
        Link worn = BY_ARMOR.get(entity.getUUID());
        if (worn != null) {
            end(worn, End.DIED);
        }
    }

    /** Before the server stops: every wearing ends, so that nobody is saved as a spectator and no construct as worn. */
    public static void stopping(MinecraftServer server) {
        for (Link link : all()) {
            end(link, End.GONE);
        }
    }

    public static void stopped() {
        BY_WEARER.clear();
        BY_ARMOR.clear();
        OFFERS.clear();
        RESTING.clear();
    }

    /** Asked when a blow would kill the wearer of a Living Armor: may it be taken whole? Set by the skills. */
    public static java.util.function.BiPredicate<Link, Float> lastStand;

    // ---- the blow ----

    /** The share of a blow this armor takes, from 0 to 1. */
    public static double share(Link link, long now) {
        Config.Worn n = Config.get().worn;
        if (link.armor != null) {
            Stage stage = T.stage(link.armor);
            if (stage == null) {
                return 0;
            }
            double percent = stage.numbers().interceptPercent;
            if (now < link.guardUntil) {
                percent = Math.max(percent, n.guardInterceptPercent);
            }
            return Math.min(0.95, (percent + zavi.livingarmor.legion.Bonus.intercept(link.armor)) / 100.0);
        }
        LivingEntity owner = Legion.owner(link.wearer.getServer(), link.construct.owner);
        return Math.min(0.95, (n.constructInterceptPercent + zavi.livingarmor.legion.Bonus.guardians(owner)) / 100.0);
    }

    /** By how much what is left of a blow is lessened, from 0 to the cap. */
    public static double protection(Link link) {
        Config.Worn n = Config.get().worn;
        double points, enchants = 0;
        if (link.armor != null) {
            Vessel.State state = Vessel.of(link.armor);
            points = (state.armor() + 2 * state.toughness()) * state.effective();
            Stage stage = T.stage(link.armor);
            if (stage != null && stage.atLeast(Stage.ENCHANTED)) {
                for (net.minecraft.world.entity.EquipmentSlot slot : Gear.ARMOR) {
                    enchants += Gear.enchantedness(link.armor.getItemBySlot(slot));
                }
            }
        } else {
            Stats stats = Stats.of(link.construct, null);
            points = (stats.armor() + 2 * stats.toughness()) * (0.5 + 0.5 * stats.condition());
            enchants = stats.enchants();
        }
        LivingEntity spirit = link.armor != null ? link.armor : Legion.owner(link.wearer.getServer(), link.construct.owner);
        enchants *= zavi.livingarmor.legion.Bonus.armament(spirit);
        return Math.min(n.protectCapPercent, points * n.protectPercentPerPoint + enchants * n.protectPercentPerEnchantLevel) / 100.0;
    }

    /** A blow is about to land on somebody. If they wear an armor, it takes its share first. */
    public static void hurt(LivingEntity entity, DamageSource source, Changeable<Float> amount) {
        Link link = BY_WEARER.get(entity.getUUID());
        if (link == null || amount.get() == null || amount.get() <= 0) {
            return;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.BYPASSES_EFFECTS)) {
            return;
        }
        Config.Worn n = Config.get().worn;
        long now = entity.level().getGameTime();
        float whole = amount.get();
        double left = whole;
        if (link.barrier > 0 && now < link.barrierUntil) {
            double stopped = Math.min(link.barrier, left);
            link.barrier -= stopped;
            left -= stopped;
            if (link.barrier <= 0) {
                mark(entity, BARRIER_MARK, false);
                entity.level().playSound(null, entity.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.8f, 1.4f);
            }
        }
        double taken = left * share(link, now);
        if (link.armor != null) {
            ServerPlayer armor = link.armor;
            double floor = armor.getMaxHealth() * n.breakBelowPercent / 100.0;
            taken = Math.min(taken, Math.max(0, (armor.getHealth() - floor) / Math.max(0.01, n.interceptedHurtsTimes)));
            double each = T.share(armor, n.interceptCostPercent) * zavi.livingarmor.legion.Bonus.interceptCost(armor);
            if (each > 0 && taken > 0) {
                double paid = T.take(armor, taken * each);
                taken = Math.min(taken, paid / each);
            }
            if (taken > 0) {
                armor.setHealth((float) Math.max(floor, armor.getHealth() - taken * n.interceptedHurtsTimes));
                // its pieces wear as worn armor does
                int by = (int) Math.max(1, taken / 4);
                for (net.minecraft.world.entity.EquipmentSlot slot : Gear.ARMOR) {
                    ItemStack piece = armor.getItemBySlot(slot);
                    if (!piece.isEmpty() && piece.isDamageableItem()) {
                        piece.hurtAndBreak(by, armor, slot);
                    }
                }
                Deeds.add(armor, Deeds.INTERCEPTED, taken);
                if (entity.getHealth() < entity.getMaxHealth() * 0.5f) {
                    Deeds.add(armor, Deeds.PROTECTED, taken);
                }
            }
            if (armor.getHealth() <= floor + 0.01) {
                link.ending = End.BROKEN;
            } else if (T.magicule(armor) < 2) {
                link.ending = End.NO_MAGICULES;
            }
        } else {
            Construct c = link.construct;
            taken = Math.min(taken, Math.max(0, c.health));
            if (n.constructReservePerDamage > 0 && taken > 0) {
                double paid = Math.min(c.reserve, taken * n.constructReservePerDamage);
                c.reserve -= paid;
                taken = Math.min(taken, paid / n.constructReservePerDamage);
            }
            if (taken > 0) {
                c.health -= taken;
                c.intercepted += taken;
                c.lastFight = now;
                c.proficiency += taken * 0.25;
                wear(c, entity, (float) taken);
            }
            double part = c.health / Math.max(1, Stats.of(c, null).health());
            if (c.health <= 0.01) {
                link.ending = End.DIED;
            } else if (c.reserve < 1) {
                link.ending = End.NO_MAGICULES;
            } else if (c.stance == Construct.Stance.DEFENSIVE && part * 100 < n.defensiveLeavesBelowPercent
                    || c.stance == Construct.Stance.PASSIVE && part * 100 < n.passiveLeavesBelowPercent) {
                link.ending = End.BROKEN;
            }
        }
        left -= taken;
        left *= 1.0 - protection(link);
        if (link.armor != null && link.ending == null && left >= entity.getHealth() && lastStand != null && lastStand.test(link, (float) left)) {
            // Guardian Intervention: the armor takes the whole of a blow that would have killed
            left = 0;
        }
        link.lastBlow = whole;
        link.lastTaken = (float) taken;
        link.lastBlowAt = now;
        amount.set((float) Math.max(0, left));
    }

    /** A worn construct's pieces wear as worn armor does. */
    private static void wear(Construct c, LivingEntity wearer, float blow) {
        if (!(wearer.level() instanceof ServerLevel level)) {
            return;
        }
        int by = (int) Math.max(1, blow / 4);
        for (int i = 0; i < 4; i++) {
            ItemStack stack = c.gear[i];
            if (!stack.isEmpty() && stack.isDamageableItem()) {
                stack.hurtAndBreak(by, level, null, item -> {});
                if (stack.isEmpty()) {
                    c.gear[i] = ItemStack.EMPTY;
                }
            }
        }
    }

    // ---- the arts of a worn Living Armor ----

    /** The worn armor uses one of its arts. Null if done, else why not. */
    public static String act(ServerPlayer armor, int art) {
        Link link = BY_ARMOR.get(armor.getUUID());
        if (link == null || link.armor != armor) {
            return "not_worn";
        }
        if (art == LEAVE) {
            end(link, End.LEFT);
            return null;
        }
        if (art < 0 || art > WARN) {
            return "nothing";
        }
        Config.Worn n = Config.get().worn;
        long now = armor.level().getGameTime();
        if (now < link.ready[art]) {
            return "cooling";
        }
        LivingEntity wearer = link.wearer;
        switch (art) {
            case BARRIER -> {
                if (!T.pay(armor, T.share(armor, n.barrierCostPercent))) {
                    return "no_magicules";
                }
                link.barrier = armor.getMaxHealth() * n.barrierPercentOfHealth / 100.0;
                link.barrierUntil = now + (long) (n.barrierSeconds * 20);
                link.ready[art] = now + (long) (n.barrierCooldown * 20);
                mark(wearer, BARRIER_MARK, true);
                wearer.level().playSound(null, wearer.blockPosition(), zavi.livingarmor.Sounds.of("barrier"), SoundSource.PLAYERS, 0.9f, 1f);
            }
            case TRANSFER -> {
                double room = T.maxMagicule(wearer) - T.magicule(wearer);
                double give = Math.min(Math.min(T.share(armor, n.transferPercent), room), T.magicule(armor) - 1);
                if (give < 1) {
                    return room < 1 ? "full" : "no_magicules";
                }
                T.take(armor, give);
                T.give(wearer, give * zavi.livingarmor.legion.Bonus.transfer(armor));
                link.ready[art] = now + (long) (n.transferCooldown * 20);
                wearer.level().playSound(null, wearer.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 1.2f);
            }
            case GUARD -> {
                if (!T.pay(armor, T.share(armor, n.guardCostPercent))) {
                    return "no_magicules";
                }
                link.guardUntil = now + (long) (n.guardSeconds * 20);
                link.ready[art] = now + (long) (n.guardCooldown * 20);
                wearer.level().playSound(null, wearer.blockPosition(), zavi.livingarmor.Sounds.of("guard"), SoundSource.PLAYERS, 1f, 1f);
            }
            default -> {
                List<LivingEntity> foes = foes(link);
                if (foes.isEmpty()) {
                    link.ready[art] = now + 20;
                    if (wearer instanceof ServerPlayer player) {
                        player.displayClientMessage(Component.translatable("psycho_living_armor.worn.warn.none").withStyle(ChatFormatting.GREEN), true);
                    }
                    armor.displayClientMessage(Component.translatable("psycho_living_armor.worn.warn.none").withStyle(ChatFormatting.GREEN), true);
                    return null;
                }
                if (!T.pay(armor, T.share(armor, n.warnCostPercent))) {
                    return "no_magicules";
                }
                link.ready[art] = now + (long) (n.warnCooldown * 20);
                for (int i = 0; i < foes.size() && i < 8; i++) {
                    foes.get(i).addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0, true, false, false));
                }
                LivingEntity nearest = foes.get(0);
                Component say = Component.translatable("psycho_living_armor.worn.warn", foes.size(), nearest.getDisplayName(),
                        Component.translatable("psycho_living_armor.worn.side." + side(wearer, nearest)), (int) Math.round(nearest.distanceTo(wearer))).withStyle(ChatFormatting.RED);
                if (wearer instanceof ServerPlayer player) {
                    player.displayClientMessage(say, true);
                    player.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, 1.6f);
                }
                armor.displayClientMessage(say, true);
            }
        }
        tell(link);
        return null;
    }

    /** What might harm the wearer, nearest first: monsters that are nobody's, and anything that is after them. */
    public static List<LivingEntity> foes(Link link) {
        LivingEntity wearer = link.wearer;
        double range = Config.get().worn.warnRange;
        UUID owner = link.owner();
        List<LivingEntity> foes = wearer.level().getEntitiesOfClass(LivingEntity.class, wearer.getBoundingBox().inflate(range, range / 2, range), e -> {
            if (e == wearer || !e.isAlive() || e instanceof ConstructEntity || owner.equals(Targeting.owner(e)) || e.getUUID().equals(owner)) {
                return false;
            }
            return e instanceof Mob mob && mob.getTarget() == wearer || Targeting.hostile(e);
        });
        foes.sort(Comparator.comparingDouble(e -> e.distanceToSqr(wearer)));
        return foes;
    }

    /** Where something is from where the wearer faces: ahead, behind, left or right. */
    static String side(LivingEntity wearer, LivingEntity other) {
        double angle = Math.toDegrees(Math.atan2(other.getZ() - wearer.getZ(), other.getX() - wearer.getX())) - 90 - wearer.getYRot();
        angle = ((angle % 360) + 540) % 360 - 180;
        return Math.abs(angle) <= 45 ? "ahead" : Math.abs(angle) >= 135 ? "behind" : angle < 0 ? "left" : "right";
    }

    // ---- the passing of time ----

    public static void tick(MinecraftServer server) {
        if (BY_WEARER.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        for (Link link : all()) {
            End end = check(link);
            if (end != null) {
                end(link, end);
                continue;
            }
            LivingEntity wearer = link.wearer;
            link.x = wearer.getX();
            link.y = wearer.getY();
            link.z = wearer.getZ();
            if (link.barrier > 0 && wearer.level().getGameTime() >= link.barrierUntil) {
                link.barrier = 0;
                mark(wearer, BARRIER_MARK, false);
            }
            if ((now - link.since) % 20 == 19) {
                end = second(link, server);
                if (end != null) {
                    end(link, end);
                    continue;
                }
            }
            if ((now - link.since) % 10 == 0) {
                tell(link);
            }
        }
    }

    /** Whether a wearing must end right now, and why. */
    static End check(Link link) {
        LivingEntity wearer = link.wearer;
        if (link.ending != null) {
            return link.ending;
        }
        if (wearer.isRemoved() && wearer.getRemovalReason() != Entity.RemovalReason.KILLED) {
            return wearer.level() != link.level || wearer.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION ? End.DIMENSION : End.GONE;
        }
        if (!wearer.isAlive()) {
            return End.WEARER_DIED;
        }
        if (wearer.level() != link.level) {
            return End.DIMENSION;
        }
        if (wearer.isSpectator()) {
            return End.GONE;
        }
        if (link.armor != null) {
            ServerPlayer armor = link.armor;
            if (armor.hasDisconnected() || armor.isRemoved()) {
                return End.GONE;
            }
            if (!armor.isAlive()) {
                return End.DIED;
            }
            if (T.stage(armor) == null) {
                return End.DISPELLED;
            }
            if (armor.gameMode.getGameModeForPlayer() != GameType.SPECTATOR || armor.getCamera() == armor) {
                // sneaking is the game's own way out of another's eyes
                return End.LEFT;
            }
            if (armor.getCamera() != wearer) {
                armor.setCamera(wearer);
            }
        } else if (link.construct.life != Construct.Life.ATTACHED) {
            return End.ORDERED;
        }
        return null;
    }

    /** A second of being worn: what it costs. Says why the wearing must end, if it must. Public so tests can let a second pass. */
    public static End second(Link link, MinecraftServer server) {
        Config.Worn n = Config.get().worn;
        if (link.armor != null) {
            ServerPlayer armor = link.armor;
            Stage stage = T.stage(armor);
            if (!T.pay(armor, T.share(armor, stage.numbers().attachUpkeepPercent))) {
                return End.NO_MAGICULES;
            }
            Deeds.add(armor, Deeds.WORN, 1);
            Config.Paths paths = Config.get().paths;
            if (stage == Stage.CELESTIAL && paths.purifySeconds > 0 && (armor.level().getGameTime() - link.since) / 20 % Math.max(1, (long) paths.purifySeconds) == 0) {
                // the Celestial armor cleanses its wearer: one harmful effect at a time, each paid for
                for (MobEffectInstance effect : new java.util.ArrayList<>(link.wearer.getActiveEffects())) {
                    if (effect.getEffect().value().getCategory() == net.minecraft.world.effect.MobEffectCategory.HARMFUL
                            && T.pay(armor, T.share(armor, paths.purifyCostPercent))) {
                        link.wearer.removeEffect(effect.getEffect());
                        break;
                    }
                }
            }
            return null;
        }
        Construct c = link.construct;
        ServerPlayer owner = server.getPlayerList().getPlayer(c.owner);
        LivingEntity master = owner != null ? owner : Legion.STAND_INS.get(c.owner);
        if (master == null || T.stage(master) == null) {
            return End.GONE;
        }
        c.reserve -= Stats.of(c, T.stage(master)).reserve() * n.constructReservePercent / 100.0;
        c.served++;
        if (c.reserve < 1) {
            c.reserve = Math.max(0, c.reserve);
            return End.NO_MAGICULES;
        }
        return null;
    }

    /** Tells the two games how the wearing stands. */
    public static void tell(Link link) {
        ServerPlayer wearer = link.wearer instanceof ServerPlayer player ? player : null;
        if (link.armor == null && wearer == null || link.armor != null && link.armor.connection == null && wearer == null) {
            return;
        }
        if (link.armor != null) {
            Net.send(link.armor, WornState.of(link, WornState.ARMOR));
        }
        if (wearer != null) {
            Net.send(wearer, WornState.of(link, WornState.WEARER));
        }
    }
}
