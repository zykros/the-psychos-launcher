package zavi.skillextras;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A Living Armor worn by somebody: the player who is the armour, the one
 * wearing it, and what the wearer gets from it.
 *
 * While worn, the armour player is in spectator mode with their view set
 * to the wearer, which is the game's own way of riding inside someone:
 * unseen, untouchable, going wherever the wearer goes, and let out by
 * sneaking. The mode they were in is written on the player (a tag that is
 * saved with them) and put back when the wearing ends, and on joining if a
 * crash got in the way.
 *
 * What the wearer gets is a set of attribute modifiers renewed every tick
 * and never saved, so they fall off by themselves when the wearing ends
 * for any reason. A share of each hit on the wearer is given back to them
 * and taken from the armour instead; an armour beaten down far enough
 * breaks and must rest before it can be worn again.
 *
 * Nothing here knows about Tensura: the race (ArmorRace) starts the
 * wearing, and ArmorEnergy does the magicules and the aura.
 */
public final class ArmorLink {
    public static final ResourceLocation MODIFIER = SkillExtras.id("living_armor");
    /** A second modifier for the one attribute (maximum health) that is both added to and scaled. */
    public static final ResourceLocation SCALING = SkillExtras.id("living_armor_scaling");
    /** The forms, and the colours an art can light the armour in. The names are part of the markers below. */
    public static final List<String> FORMS = List.of("living_armor", "guardian_armor", "fortress_armor", "cursed_armor", "berserker_armor", "sovereign_armor");
    public static final List<String> COLOURS = List.of("red", "gold", "blue", "violet", "orange", "white");

    /**
     * Markers on the wearer's armour attribute, worth nothing, that say which form is worn and which
     * colour it is lit in. The game sends a creature's armour attribute, modifiers and all, to everyone
     * who can see it; that is how each player's game knows to draw the armour (client/LivingArmorLayer).
     * Nothing about the armour player itself reaches anyone: a spectator is not sent to other players.
     */
    public static ResourceLocation look(String form) {
        return SkillExtras.id("look_" + form);
    }

    public static ResourceLocation lit(String colour) {
        return SkillExtras.id("fx_" + colour);
    }
    private static final String MODE_TAG = "tensura_skill_extras_worn_";
    private static final Vector3f STEEL = new Vector3f(0.62f, 0.72f, 0.85f);

    /**
     * What one form of the armour does for (and to) its wearer, all as fractions (0.1 is 10%). The first
     * five are shares of the armour player's own armour, toughness, maximum health, attack and knockback
     * resistance; the next four change the wearer's own maximum health, attack speed, speed and jump.
     */
    public record Form(String id, double armor, double toughness, double health, double attack, double knockbackResistance,
                       double wearerHealth, double attackSpeed, double speed, double jump, double lifesteal, double share, boolean savesLife) {
        public static Form of(String id, Config.ArmorForm f) {
            return new Form(id, f.armorPercent / 100.0, f.toughnessPercent / 100.0, f.healthPercent / 100.0, f.attackPercent / 100.0, f.knockbackPercent / 100.0,
                    f.wearerHealthPercent / 100.0, f.wearerAttackSpeedPercent / 100.0, f.wearerSpeedPercent / 100.0, f.wearerJumpPercent / 100.0,
                    f.wearerLifestealPercent / 100.0, f.damageSharePercent / 100.0, f.savesWearersLife);
        }
    }

    /**
     * What the armour's support skills add for its wearer on top of its form, set afresh each second by
     * whoever runs those skills (ArmorEnergy). negate is the share of each hit that simply does not land.
     */
    public record Boost(double armor, double toughness, double speed, double attackSpeed, double negate) {
        public static final Boost NONE = new Boost(0, 0, 0, 0, 0);
    }

    /** Why a wearing ended. */
    public enum End { LEFT, TAKEN_OFF, BROKEN, OUT_OF_MAGICULES, WEARER_GONE, NO_LONGER_ARMOR, SERVER_STOPPING }

    public static final class Link {
        public final ServerPlayer armor;
        public final LivingEntity wearer;
        public final Form form;
        final GameType modeBefore;
        int age;
        /** See Boost. */
        public Boost boost = Boost.NONE;
        /** Notes for whoever counts the wearing and its cost (ArmorEnergy): counted once, and whether the wearer is paying. */
        public boolean counted, wearerPaying;
        /** Health the armour has lost to blows meant for its wearer and not yet counted (ArmorEnergy counts it). */
        public double bruised;
        /** The wearer's health as a blow began, to measure what the blow really took. */
        float healthBefore = -1;
        /** What its arts are doing just now (ArmorArts). */
        public final ArmorArts.State arts = new ArmorArts.State();
        /** A wearing that is not charged for or counted: the tests' and the picture client's, whose armour is no Living Armor. */
        public boolean free;

        Link(ServerPlayer armor, LivingEntity wearer, Form form, GameType modeBefore) {
            this.armor = armor;
            this.wearer = wearer;
            this.form = form;
            this.modeBefore = modeBefore;
        }
    }

    private record Request(ServerPlayer armor, Form form, int expires) {}

    private static final Map<UUID, Link> byArmor = new HashMap<>();
    private static final Map<UUID, Link> byWearer = new HashMap<>();
    private static final Map<UUID, Request> requests = new HashMap<>();   // by the player asked
    private static final Map<UUID, Integer> restingUntil = new HashMap<>(); // broken armours, by server tick
    private static boolean sharing;   // true while the armour's share of a hit is being worked out, so that is not shared again

    private ArmorLink() {}

    static void register() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            Link link = byWearer.get(entity.getUUID());
            if (link != null && !sharing) {
                link.healthBefore = entity.getHealth() + entity.getAbsorptionAmount();
            }
            return true;
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> afterDamage(entity, source.getEntity(), taken));
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !savedByArmor(entity));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> leaving(handler.player));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> restoreMode(handler.player));
    }

    // ---- asking and answering ----

    /**
     * The armour asks a player to wear it. Returns null when the request went out, or the name of the
     * message saying why not (the caller shows it to the armour).
     */
    public static String request(ServerPlayer armor, ServerPlayer target, Form form) {
        String no = cannot(armor, target);
        if (no != null) {
            return no;
        }
        int now = armor.server.getTickCount();
        requests.put(target.getUUID(), new Request(armor, form, now + (int) (Config.get().armorRequestSeconds * 20)));
        MutableComponent yes = Component.translatable("tensura_skill_extras.armor.yes").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/livingarmor yes")));
        MutableComponent nope = Component.translatable("tensura_skill_extras.armor.no").withStyle(s -> s.withColor(ChatFormatting.RED).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/livingarmor no")));
        target.sendSystemMessage(Component.translatable("tensura_skill_extras.armor.asks", armor.getDisplayName(),
                Component.translatable("tensura_skill_extras.race." + form.id())).withStyle(ChatFormatting.AQUA)
                .append(" ").append(yes).append(" ").append(nope));
        armor.sendSystemMessage(Component.translatable("tensura_skill_extras.armor.asked", target.getDisplayName()).withStyle(ChatFormatting.AQUA));
        return null;
    }

    /** The asked player answers. Returns false when nobody had asked them (or the asking had run out). */
    public static boolean answer(ServerPlayer target, boolean yes) {
        Request request = requests.remove(target.getUUID());
        if (request == null || request.expires() < target.server.getTickCount()) {
            return false;
        }
        ServerPlayer armor = request.armor();
        if (armor.hasDisconnected() || armor.isRemoved()) {
            return false;
        }
        if (!yes) {
            armor.sendSystemMessage(Component.translatable("tensura_skill_extras.armor.refused", target.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return true;
        }
        String no = cannot(armor, target);
        if (no != null) {
            armor.sendSystemMessage(Component.translatable(no, target.getDisplayName()).withStyle(ChatFormatting.RED));
            target.sendSystemMessage(Component.translatable("tensura_skill_extras.armor.too_late").withStyle(ChatFormatting.RED));
            return true;
        }
        equip(armor, target, request.form());
        return true;
    }

    /** Why this armour cannot be worn by this player right now, as a message name, or null if it can. */
    private static String cannot(ServerPlayer armor, LivingEntity target) {
        Integer rest = restingUntil.get(armor.getUUID());
        if (rest != null && rest > armor.server.getTickCount()) {
            return "tensura_skill_extras.armor.resting";
        }
        if (armor == target || !armor.isAlive() || !target.isAlive() || armor.isSpectator() || target.isSpectator()) {
            return "tensura_skill_extras.armor.cannot";
        }
        if (armor.level() != target.level() || armor.distanceToSqr(target) > square(Config.get().armorRange + 1)) {
            return "tensura_skill_extras.armor.too_far";
        }
        if (byArmor.containsKey(armor.getUUID()) || byArmor.containsKey(target.getUUID())) {
            return "tensura_skill_extras.armor.cannot";   // an armour that is being worn can neither wear nor be worn
        }
        if (byWearer.containsKey(target.getUUID())) {
            return "tensura_skill_extras.armor.already_wearing";
        }
        if (byWearer.containsKey(armor.getUUID())) {
            return "tensura_skill_extras.armor.cannot";
        }
        return null;
    }

    private static double square(double x) {
        return x * x;
    }

    // ---- putting on and taking off ----

    /** Puts the armour on its wearer at once (the asking is done by request and answer). False if it cannot be. */
    public static boolean equip(ServerPlayer armor, LivingEntity wearer, Form form) {
        if (cannot(armor, wearer) != null) {
            return false;
        }
        GameType before = armor.gameMode.getGameModeForPlayer();
        Link link = new Link(armor, wearer, form, before);
        armor.addTag(MODE_TAG + before.getName());
        armor.setGameMode(GameType.SPECTATOR);
        armor.setCamera(wearer);
        byArmor.put(armor.getUUID(), link);
        byWearer.put(wearer.getUUID(), link);
        renew(link);
        wearer.level().playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.2f, 0.8f);
        puff(link, 24);
        armor.sendSystemMessage(Component.translatable("tensura_skill_extras.armor.worn_by", wearer.getDisplayName()).withStyle(ChatFormatting.AQUA));
        if (wearer instanceof ServerPlayer player) {
            MutableComponent off = Component.translatable("tensura_skill_extras.armor.take_off").withStyle(s -> s.withColor(ChatFormatting.YELLOW).withBold(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/livingarmor remove")));
            player.sendSystemMessage(Component.translatable("tensura_skill_extras.armor.wearing", armor.getDisplayName()).withStyle(ChatFormatting.AQUA).append(" ").append(off));
        }
        return true;
    }

    /** Ends the wearing this armour is part of, if any. */
    public static boolean unequip(UUID armor, End why) {
        Link link = byArmor.remove(armor);
        if (link == null) {
            return false;
        }
        byWearer.remove(link.wearer.getUUID());
        strip(link.wearer);
        ServerPlayer a = link.armor;
        if (a.getCamera() != a) {
            a.setCamera(a);
        }
        if (!a.hasDisconnected() && !a.isRemoved() && link.wearer.level() == a.level()) {
            a.teleportTo(link.wearer.getX(), link.wearer.getY(), link.wearer.getZ());   // steps out where the wearer stands
        }
        a.setGameMode(link.modeBefore);
        clearModeTag(a);
        if (why == End.BROKEN) {
            restingUntil.put(armor, a.server.getTickCount() + (int) (Config.get().armorBreakCooldownSeconds * 20));
        }
        if (why != End.SERVER_STOPPING) {
            link.wearer.level().playSound(null, link.wearer.getX(), link.wearer.getY(), link.wearer.getZ(),
                    why == End.BROKEN ? SoundEvents.ITEM_BREAK : SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 1.2f, 0.8f);
            String message = "tensura_skill_extras.armor.end." + why.name().toLowerCase(java.util.Locale.ROOT);
            a.sendSystemMessage(Component.translatable(message, link.wearer.getDisplayName()).withStyle(ChatFormatting.GRAY));
            if (link.wearer instanceof ServerPlayer player && !player.hasDisconnected()) {
                player.sendSystemMessage(Component.translatable(message + ".wearer", a.getDisplayName()).withStyle(ChatFormatting.GRAY));
            }
        }
        return true;
    }

    /** The wearer throws their armour off. False if they wear none. */
    public static boolean takeOff(LivingEntity wearer) {
        Link link = byWearer.get(wearer.getUUID());
        return link != null && unequip(link.armor.getUUID(), End.TAKEN_OFF);
    }

    public static Link linkOfArmor(UUID armor) {
        return byArmor.get(armor);
    }

    public static Link linkOfWearer(UUID wearer) {
        return byWearer.get(wearer);
    }

    public static boolean worn(UUID armor) {
        return byArmor.containsKey(armor);
    }

    /** Lines telling an armour how far along it is towards what it can learn; filled in by the Tensura side. */
    public static java.util.function.Function<ServerPlayer, List<Component>> progress = player -> List.of();

    /** Makes the wearer's numbers match the link's form and boost now, without waiting for the next tick. */
    public static void refresh(Link link) {
        if (byArmor.get(link.armor.getUUID()) == link) {
            renew(link);
        }
    }

    public static List<Link> links() {
        return new ArrayList<>(byArmor.values());
    }

    /** Whether this armour is broken and resting, and cannot be worn yet. */
    public static boolean resting(ServerPlayer armor) {
        Integer until = restingUntil.get(armor.getUUID());
        return until != null && until > armor.server.getTickCount();
    }

    // ---- every tick ----

    static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (!requests.isEmpty() && now % 20 == 0) {
            requests.values().removeIf(r -> r.expires() < now);
        }
        if (byArmor.isEmpty()) {
            return;
        }
        for (Link link : links()) {
            link.age++;
            ServerPlayer armor = link.armor;
            LivingEntity wearer = link.wearer;
            if (!wearer.isAlive() || wearer.isRemoved() || wearer.level() != armor.level() || wearer.isSpectator()
                    || wearer instanceof ServerPlayer p && p.hasDisconnected()) {
                unequip(armor.getUUID(), End.WEARER_GONE);
            } else if (!armor.isAlive() || armor.isRemoved() || armor.hasDisconnected() || !armor.isSpectator()
                    || link.age > 2 && armor.getCamera() != wearer) {
                unequip(armor.getUUID(), End.LEFT);   // sneaking lets go of the view, which is how the armour leaves
            } else {
                ArmorArts.tick(link, now);
                renew(link);
                if (link.age % 10 == 0) {
                    puff(link, 3);
                }
            }
        }
    }

    /** Sets what the wearer gets from the armour for this tick: shares of the armour's own body as it is now. */
    private static void renew(Link link) {
        Form f = link.form;
        Boost b = link.boost;
        ServerPlayer a = link.armor;
        LivingEntity w = link.wearer;
        set(w, Attributes.ARMOR, MODIFIER, rounded(a.getAttributeValue(Attributes.ARMOR) * f.armor() + b.armor()), Operation.ADD_VALUE);
        set(w, Attributes.ARMOR_TOUGHNESS, MODIFIER, rounded(a.getAttributeValue(Attributes.ARMOR_TOUGHNESS) * f.toughness() + b.toughness()), Operation.ADD_VALUE);
        set(w, Attributes.MAX_HEALTH, MODIFIER, rounded(a.getMaxHealth() * f.health()), Operation.ADD_VALUE);
        set(w, Attributes.MAX_HEALTH, SCALING, f.wearerHealth(), Operation.ADD_MULTIPLIED_TOTAL);
        set(w, Attributes.KNOCKBACK_RESISTANCE, MODIFIER, rounded(a.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) * f.knockbackResistance()), Operation.ADD_VALUE);
        set(w, Attributes.ATTACK_DAMAGE, MODIFIER, rounded(a.getAttributeValue(Attributes.ATTACK_DAMAGE) * f.attack()), Operation.ADD_VALUE);
        set(w, Attributes.ATTACK_SPEED, MODIFIER, f.attackSpeed() + b.attackSpeed(), Operation.ADD_MULTIPLIED_TOTAL);
        set(w, Attributes.MOVEMENT_SPEED, MODIFIER, f.speed() + b.speed() + link.arts.speed(now(link)), Operation.ADD_MULTIPLIED_TOTAL);
        set(w, Attributes.JUMP_STRENGTH, MODIFIER, f.jump(), Operation.ADD_MULTIPLIED_TOTAL);
        if (w.getHealth() > w.getMaxHealth()) {
            w.setHealth(w.getMaxHealth());   // a form that lowers the wearer's health
        }
        String colour = link.arts.colour(now(link));
        AttributeInstance armour = w.getAttribute(Attributes.ARMOR);
        if (armour != null) {
            for (String form : FORMS) {
                mark(armour, look(form), form.equals(f.id()));
            }
            for (String c : COLOURS) {
                mark(armour, lit(c), c.equals(colour));
            }
        }
    }

    private static int now(Link link) {
        return link.armor.server.getTickCount();
    }

    /** To a hundredth, so a number that wobbles in its last decimals is not sent to every player every tick. */
    private static double rounded(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static void mark(AttributeInstance instance, ResourceLocation id, boolean on) {
        boolean has = instance.getModifier(id) != null;
        if (on && !has) {
            instance.addTransientModifier(new AttributeModifier(id, 0, Operation.ADD_VALUE));
        } else if (!on && has) {
            instance.removeModifier(id);
        }
    }

    private static void strip(LivingEntity wearer) {
        for (Holder<Attribute> attribute : List.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS, Attributes.MAX_HEALTH, Attributes.KNOCKBACK_RESISTANCE,
                Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED, Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
            set(wearer, attribute, MODIFIER, 0, Operation.ADD_VALUE);
        }
        set(wearer, Attributes.MAX_HEALTH, SCALING, 0, Operation.ADD_VALUE);
        AttributeInstance armour = wearer.getAttribute(Attributes.ARMOR);
        if (armour != null) {
            FORMS.forEach(form -> mark(armour, look(form), false));
            COLOURS.forEach(colour -> mark(armour, lit(colour), false));
        }
        if (wearer.getHealth() > wearer.getMaxHealth()) {
            wearer.setHealth(wearer.getMaxHealth());
        }
    }

    private static void set(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id, double amount, Operation how) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier has = instance.getModifier(id);
        if (amount == 0) {
            if (has != null) {
                instance.removeModifier(id);
            }
        } else if (has == null || has.amount() != amount || has.operation() != how) {
            instance.removeModifier(id);
            instance.addTransientModifier(new AttributeModifier(id, amount, how));
        }
    }

    /** A little steel-coloured dust about the wearer. (Dust only: the pack draws other particles enormous.) */
    private static void puff(Link link, int count) {
        if (link.wearer.level() instanceof ServerLevel world) {
            world.sendParticles(new DustParticleOptions(STEEL, 1.0f), link.wearer.getX(), link.wearer.getY() + link.wearer.getBbHeight() * 0.55, link.wearer.getZ(),
                    count, link.wearer.getBbWidth() * 0.45, link.wearer.getBbHeight() * 0.3, link.wearer.getBbWidth() * 0.45, 0);
        }
    }

    // ---- damage ----

    /** After a hit: the armour takes its share of what its wearer took, and a wearer who dealt it may be healed by it. */
    private static void afterDamage(LivingEntity hurt, net.minecraft.world.entity.Entity by, float taken) {
        if (sharing || taken <= 0) {
            return;
        }
        if (by instanceof LivingEntity attacker) {
            Link link = byWearer.get(attacker.getUUID());
            if (link != null && attacker.isAlive()) {
                if (link.form.lifesteal() > 0) {
                    attacker.heal((float) (taken * link.form.lifesteal()));
                }
                sharing = true;
                try {
                    ArmorArts.wearerStruck(link, hurt, now(link));   // an Empower waiting for this blow
                } finally {
                    sharing = false;
                }
            }
        }
        Link link = byWearer.get(hurt.getUUID());
        if (link == null || !hurt.isAlive()) {
            return;
        }
        int now = now(link);
        // What the blow really took, measured: the figure handed to this event is not the health lost once
        // the wearer has armour on (and other mods change how armour counts).
        if (link.healthBefore >= 0) {
            taken = Math.max(0, link.healthBefore - (hurt.getHealth() + hurt.getAbsorptionAmount()));
            link.healthBefore = -1;
        }
        if (taken <= 0) {
            return;
        }
        double negate = Math.max(0, Math.min(1, link.boost.negate()));
        double portion = link.arts.bulwark(now) ? 1 : link.form.share();   // a Bulwark takes it all
        float share = (float) (taken * Math.min(portion, 1 - negate));
        float back = share + (float) (taken * negate);
        sharing = true;
        try {
            if (back > 0) {
                hurt.setHealth(Math.min(hurt.getMaxHealth(), hurt.getHealth() + back));
            }
            if (by instanceof LivingEntity attacker && attacker != hurt) {
                ArmorArts.wearerHurt(link, attacker, taken, now);   // a Retribution
            }
            if (share > 0 && byArmor.get(link.armor.getUUID()) == link) {
                bruise(link, (float) (share * Config.get().armorHitMultiplier));
            }
        } finally {
            sharing = false;
        }
    }

    /** Takes this much health from the armour; it breaks rather than die of it. */
    static void bruise(Link link, float amount) {
        float floor = (float) Math.min(Config.get().armorBreakHealth, link.armor.getMaxHealth());
        float left = link.armor.getHealth() - amount;
        link.bruised += Math.min(amount, Math.max(0, link.armor.getHealth() - floor));
        if (left <= floor) {
            link.armor.setHealth(Math.max(1f, Math.min(floor, link.armor.getHealth())));
            unequip(link.armor.getUUID(), End.BROKEN);
        } else {
            link.armor.setHealth(left);
        }
    }

    /** A blow that would kill the wearer of a form that saves lives: the armour breaks instead. True if it did. */
    private static boolean savedByArmor(LivingEntity dying) {
        Link link = byWearer.get(dying.getUUID());
        if (link == null || !link.form.savesLife()) {
            return false;
        }
        dying.setHealth(Math.min(dying.getMaxHealth(), 4f));
        link.armor.setHealth(Math.max(1f, Math.min((float) Config.get().armorBreakHealth, link.armor.getHealth())));
        unequip(link.armor.getUUID(), End.BROKEN);
        return true;
    }

    // ---- leaving, joining, stopping ----

    private static void leaving(ServerPlayer player) {
        requests.remove(player.getUUID());
        requests.values().removeIf(r -> r.armor() == player);
        if (!unequip(player.getUUID(), End.LEFT)) {
            Link link = byWearer.get(player.getUUID());
            if (link != null) {
                unequip(link.armor.getUUID(), End.WEARER_GONE);
            }
        }
    }

    /** A player who was an armour when the server went down without warning is still a spectator: put that right. */
    static void restoreMode(ServerPlayer player) {
        if (byArmor.containsKey(player.getUUID())) {
            return;
        }
        for (String tag : new ArrayList<>(player.getTags())) {
            if (tag.startsWith(MODE_TAG)) {
                GameType mode = GameType.byName(tag.substring(MODE_TAG.length()), GameType.SURVIVAL);
                if (player.isSpectator()) {
                    player.setGameMode(mode);
                }
                player.removeTag(tag);
            }
        }
    }

    private static void clearModeTag(ServerPlayer player) {
        for (String tag : new ArrayList<>(player.getTags())) {
            if (tag.startsWith(MODE_TAG)) {
                player.removeTag(tag);
            }
        }
    }

    static void clear(MinecraftServer server) {
        for (Iterator<Link> it = links().iterator(); it.hasNext();) {
            unequip(it.next().armor.getUUID(), End.SERVER_STOPPING);
        }
        requests.clear();
        restingUntil.clear();
    }
}
