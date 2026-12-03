package zavi.livingworld;

import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.FleeEntityGoal;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtCustomerGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.StopFollowingCustomerGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.potion.Potions;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradedItem;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

import java.util.EnumSet;
import java.util.List;

/**
 * The people of the world's towns. One class is all of them; what one is
 * comes from its look (who it is to the eye), its job (what it does all
 * day), its nation, and a temperament of its own.
 *
 * They keep a day: at their work by day, together in the square towards
 * evening, at home by night and when it rains. Shopkeepers sell their
 * nation's goods, dearer or cheaper by how the customer stands with that
 * nation, and not at all to someone unwelcome. Commoners run from
 * monsters; guards and adventurers fight them, call each other in, back
 * off when badly hurt, and will not throw themselves at something far
 * beyond them. Nobody here knows who a player is until the player has
 * done something where it could be seen.
 */
public class FolkEntity extends MerchantEntity {
    /** Who it is to the eye: its picture, its size, the voice it speaks with, and the names its kind are given. */
    public enum Look {
        HUMAN_MERCHANT(1f, "merchant", Names.MAN), HUMAN_FARMER(0.96f, "farmer", Names.WOMAN), HUMAN_INNKEEPER(1.02f, "innkeeper", Names.MAN),
        HUMAN_GUARD(1.02f, "guard", Names.MAN), HUMAN_SWORDSMAN(1f, "swordsman", Names.MAN), HUMAN_MAGE(0.96f, "mage", Names.WOMAN),
        HUMAN_CLERK(0.96f, "clerk", Names.WOMAN), GUILDMASTER(1.08f, "guildmaster", Names.MAN), GOBLIN(0.72f, "goblin", Names.GOBLIN),
        HOBGOBLIN_GUARD(1.02f, "hobgoblin", Names.GOBLIN), ONI_WARRIOR(1.08f, "oni_warrior", Names.ONI_MAN), ONI_MAIDEN(0.98f, "oni_maiden", Names.ONI_WOMAN),
        ONI_GENERAL(1.14f, "oni_general", Names.ONI_MAN), ORC_WORKER(1.2f, "orc_worker", Names.ORC), LIZARDFOLK(1.06f, "lizardfolk", Names.LIZARD),
        DWARF_SMITH(0.82f, "dwarf_smith", Names.DWARF), DWARF_GUARD(0.84f, "dwarf_guard", Names.DWARF), DWARF_KING(0.96f, "dwarf_king", Names.DWARF);

        public final float scale;
        public final String voice;
        final String[] names;

        Look(float scale, String voice, String[] names) {
            this.scale = scale;
            this.voice = voice;
            this.names = names;
        }

        public String texture() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public enum Job {
        SMITH("Smith"), MERCHANT("Merchant"), INNKEEPER("Innkeeper"), FARMER("Farmer"), GUARD("Guard"), ADVENTURER("Adventurer"), CLERK("Guild Clerk"),
        HEALER("Healer"), LEADER(""), VILLAGER("");

        public final String title;

        Job(String title) {
            this.title = title;
        }

        public boolean fights() {
            return this == GUARD || this == ADVENTURER || this == LEADER;
        }

        public boolean sells() {
            return this == SMITH || this == MERCHANT || this == INNKEEPER || this == FARMER || this == HEALER;
        }
    }

    static final class Names {
        static final String[] MAN = {"Tobin", "Aldric", "Hale", "Corwin", "Bram", "Edric", "Garrick", "Lowen", "Marten", "Osric", "Perrin", "Rolf", "Wystan", "Joss"};
        static final String[] WOMAN = {"Elsa", "Maren", "Linnet", "Ysolde", "Brida", "Carys", "Dalla", "Fenna", "Greta", "Ilse", "Kerra", "Mirel", "Nessa", "Tamsin"};
        static final String[] GOBLIN = {"Gomo", "Rego", "Haru", "Goza", "Tibi", "Mogu", "Zuki", "Pako", "Nibu", "Kiro", "Gato", "Riri"};
        static final String[] ONI_MAN = {"Kaen", "Raizo", "Tetsuo", "Gin", "Souma", "Kuroto", "Jinbei", "Hayate"};
        static final String[] ONI_WOMAN = {"Sumire", "Akane", "Tsubaki", "Kohana", "Sayo", "Mizuki", "Hotaru", "Yura"};
        static final String[] ORC = {"Dorg", "Burak", "Gorm", "Thok", "Haldo", "Murg", "Boruk", "Zorn"};
        static final String[] LIZARD = {"Ssarak", "Abiro", "Garuk", "Zeth", "Issha", "Rakoth"};
        static final String[] DWARF = {"Brannoch", "Dorin", "Kaldur", "Thrain", "Garm", "Mordek", "Bofrin", "Hildur", "Vestri", "Durik"};
    }

    private static final TrackedData<Integer> LOOK = DataTracker.registerData(FolkEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> JOB = DataTracker.registerData(FolkEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final String[] TEMPER = {"brave", "timid", "greedy", "kind", "gruff"};

    private Faction faction = Faction.BRIGHTMOOR;
    private BlockPos home, work, meet;
    private int temper, restock, lastWord = -400, lastStruck = -100, safeUntil;
    private boolean fighting;
    public final Caster caster = new Caster();

    public FolkEntity(EntityType<? extends FolkEntity> type, World world) {
        super(type, world);
    }

    public static DefaultAttributeContainer.Builder attributes(int tier) {
        // tier 0: townsfolk; 1: soldiers and adventurers; 2: the heads of the nations.
        return MobEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, tier == 0 ? 24 : tier == 1 ? 60 : 400)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, tier == 0 ? 2 : tier == 1 ? 8 : 22).add(EntityAttributes.GENERIC_ARMOR, tier == 0 ? 2 : tier == 1 ? 10 : 18)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, tier == 2 ? 0.36 : 0.3).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 40)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, tier == 0 ? 0 : tier == 1 ? 0.4 : 0.9);
    }

    /** A person of a look and a job, of the right standing in the world for that job. */
    public static FolkEntity make(ServerWorld world, Look look, Job job, Faction faction) {
        EntityType<FolkEntity> type = job == Job.LEADER ? LivingWorld.LEADER : job.fights() ? LivingWorld.SOLDIER : LivingWorld.FOLK;
        FolkEntity f = type.create(world);
        if (f != null) {
            f.dataTracker.set(LOOK, look.ordinal());
            f.dataTracker.set(JOB, job.ordinal());
            f.faction = faction;
            f.temper = f.random.nextInt(TEMPER.length);
            String name = look.names[f.random.nextInt(look.names.length)];
            f.setCustomName(Text.literal(job.title.isEmpty() ? name : name + ", " + job.title));
        }
        return f;
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(LOOK, 0);
        builder.add(JOB, Job.VILLAGER.ordinal());
    }

    public Look look() {
        return Look.values()[Math.floorMod(dataTracker.get(LOOK), Look.values().length)];
    }

    public Job job() {
        return Job.values()[Math.floorMod(dataTracker.get(JOB), Job.values().length)];
    }

    public Faction faction() {
        return faction;
    }

    public String temper() {
        return TEMPER[temper];
    }

    public boolean isCasting() {
        return caster.winding();
    }

    /** Where it lives, where it works, and where its town gathers of an evening. */
    public void settle(BlockPos home, BlockPos work, BlockPos meet) {
        this.home = home;
        this.work = work;
        this.meet = meet;
        setPositionTarget(work != null ? work : getBlockPos(), 48);
    }

    private boolean soldier() {
        return getType() != LivingWorld.FOLK;
    }

    /** How strong it knows itself to be, in the same measure as Tensura's EP. */
    double power() {
        return getType() == LivingWorld.LEADER ? 250000 : soldier() ? 6000 : 800;
    }

    /** Something no sane guard picks a fight with: far beyond it. (Without Tensura nothing reads as such.) */
    boolean beyondMe(LivingEntity e) {
        return Tensura.ep(e) > power() * 8;
    }

    static boolean spared(LivingEntity e) {
        return e instanceof FolkEntity || LivingWorld.settings().guardsSpare.contains(Registries.ENTITY_TYPE.getId(e.getType()).toString());
    }

    boolean enemy(LivingEntity e) {
        if (spared(e) || e instanceof CreeperEntity) {
            return false;
        }
        return e instanceof RaiderEntity || e instanceof Monster;
    }

    private boolean outlaw(LivingEntity e) {
        return e instanceof ServerPlayerEntity p && !p.isCreative() && !p.isSpectator() && faction != null
                && WorldState.of(p.getServer()).standing(p, faction) <= LivingWorld.settings().outlawBelow;
    }

    /** What it runs from: a commoner from any monster near, a fighter only when badly hurt or hopelessly outmatched. */
    boolean frightens(LivingEntity e) {
        if (!soldier()) {
            return enemy(e) || e == getAttacker() || outlaw(e) && temper == 1;
        }
        return e == getTarget() && getType() != LivingWorld.LEADER && getHealth() < getMaxHealth() * (temper == 0 ? 0.15f : 0.3f) || enemy(e) && beyondMe(e);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(1, new StopFollowingCustomerGoal(this));
        goalSelector.add(1, new LookAtCustomerGoal(this));
        goalSelector.add(2, new FleeEntityGoal<>(this, LivingEntity.class, e -> true, 10f, 1.0, 1.25, this::frightens));
        if (soldier()) {
            goalSelector.add(3, new MeleeAttackGoal(this, 1.1, true) {
                @Override
                public boolean canStart() {
                    return look() != Look.HUMAN_MAGE && super.canStart();
                }
            });
            targetSelector.add(1, new RevengeGoal(this).setGroupRevenge());
            targetSelector.add(2, new ActiveTargetGoal<>(this, MobEntity.class, 5, true, false, e -> enemy(e) && !beyondMe(e)));
            targetSelector.add(3, new ActiveTargetGoal<>(this, PlayerEntity.class, 10, true, false, this::outlaw));
        }
        goalSelector.add(4, new Routine());
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.6) {
            @Override
            public boolean canStart() {
                return !atRest() && super.canStart();
            }
        });
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 8f));
        goalSelector.add(7, new LookAroundGoal(this));
    }

    /** Home and still: at night, and in the rain, for all but those on watch. */
    boolean atRest() {
        return home != null && spot() == home && home.getSquaredDistance(getBlockPos()) < 16;
    }

    /** Where it ought to be just now. */
    BlockPos spot() {
        long time = getWorld().getTimeOfDay() % 24000;
        if (job() == Job.GUARD || job() == Job.LEADER) {
            return work;
        }
        if (getWorld().isRaining() && home != null) {
            return home;
        }
        return time >= 500 && time < 11000 ? work : time >= 11000 && time < 13000 && meet != null ? meet : home;
    }

    /** Walks to wherever the hour says it should be. */
    class Routine extends Goal {
        private BlockPos to;

        Routine() {
            setControls(EnumSet.of(Control.MOVE));
        }

        @Override
        public boolean canStart() {
            if (getTarget() != null || hasCustomer() || random.nextInt(40) != 0) {
                return false;
            }
            to = spot();
            return to != null && to.getSquaredDistance(getBlockPos()) > (job() == Job.GUARD ? 36 : 9);
        }

        @Override
        public void start() {
            getNavigation().startMovingTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.7);
        }

        @Override
        public boolean shouldContinue() {
            return !getNavigation().isIdle() && getTarget() == null;
        }
    }

    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        if (reason == SpawnReason.SPAWN_EGG || reason == SpawnReason.COMMAND) {   // from an egg: somebody of this standing, at random
            List<Look> fits = new java.util.ArrayList<>();
            for (Look l : Look.values()) {
                boolean head = l == Look.ONI_GENERAL || l == Look.DWARF_KING || l == Look.GUILDMASTER;
                boolean arms = l == Look.HUMAN_GUARD || l == Look.HUMAN_SWORDSMAN || l == Look.HUMAN_MAGE || l == Look.HOBGOBLIN_GUARD || l == Look.ONI_WARRIOR || l == Look.LIZARDFOLK || l == Look.DWARF_GUARD;
                if (getType() == LivingWorld.LEADER ? head : getType() == LivingWorld.SOLDIER ? arms : !head && !arms) {
                    fits.add(l);
                }
            }
            Look look = fits.get(random.nextInt(fits.size()));
            Job job = getType() == LivingWorld.LEADER ? Job.LEADER : getType() == LivingWorld.SOLDIER ? (look.name().endsWith("GUARD") ? Job.GUARD : Job.ADVENTURER)
                    : switch (look) {
                        case HUMAN_MERCHANT, GOBLIN -> Job.MERCHANT;
                        case HUMAN_FARMER, ORC_WORKER -> Job.FARMER;
                        case HUMAN_INNKEEPER -> Job.INNKEEPER;
                        case HUMAN_CLERK -> Job.CLERK;
                        case ONI_MAIDEN -> Job.HEALER;
                        default -> Job.SMITH;
                    };
            dataTracker.set(LOOK, look.ordinal());
            dataTracker.set(JOB, job.ordinal());
            faction = look.name().startsWith("DWARF") ? Faction.IRONHOLD : look.name().startsWith("HUMAN") || look == Look.GUILDMASTER ? Faction.BRIGHTMOOR : Faction.FEDERATION;
            temper = random.nextInt(TEMPER.length);
            String name = look.names[random.nextInt(look.names.length)];
            setCustomName(Text.literal(job.title.isEmpty() ? name : name + ", " + job.title));
        }
        setPersistent();
        return super.initialize(world, difficulty, reason, data);
    }

    // ---- meeting a player ----

    private void say(PlayerEntity to, String line) {
        to.sendMessage(Text.literal("<" + getName().getString() + "> ").formatted(Formatting.YELLOW).append(Text.literal(line).formatted(Formatting.WHITE)), false);
    }

    private void voice(String moment) {
        SoundEvent line = Sounds.voice(look().voice, moment);
        if (line != null && age - lastWord > 300) {
            lastWord = age;
            getWorld().playSound(null, getX(), getEyeY(), getZ(), line, SoundCategory.NEUTRAL, 1.2f, 1f);
        }
    }

    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (!isAlive() || hasCustomer() || hand != Hand.MAIN_HAND) {
            return super.interactMob(player, hand);
        }
        if (player instanceof ServerPlayerEntity p) {
            WorldState state = WorldState.of(p.getServer());
            int rep = state.standing(p, faction);
            Settings settings = LivingWorld.settings();
            if (job() == Job.CLERK) {
                voice("greet");
                if (Guild.where(p).joined) {
                    say(p, "Welcome back. The board has today's work, and you can be paid at any board in the land.");
                    Guild.status(p);
                } else {
                    say(p, "New face? The Adventurers' Guild takes anyone who can hold a blade and read a notice. Rank F, like everybody once.");
                    Guild.join(p);
                }
            } else if (job().sells() && !p.isSneaking()) {
                if (rep < settings.noTradeBelow) {
                    say(p, temper == 4 ? "Not to you. Move along." : "I... would rather not do business with you. Please go.");
                } else if (!getOffers().isEmpty()) {
                    for (TradeOffer offer : getOffers()) {   // dearer for a stranger, cheaper for a friend
                        offer.clearSpecialPrice();
                        if (offer.getSellItem().getItem() != Tensura.coin(0) && offer.getSellItem().getItem() != Tensura.coin(1)) {
                            int base = offer.getOriginalFirstBuyItem().getCount();
                            double by = (rep >= 75 ? -0.25 : rep >= 40 ? -0.15 : rep >= 15 ? -0.05 : rep < 0 ? 0.2 : 0) + (temper == 2 ? 0.1 : 0);
                            offer.increaseSpecialPrice((int) Math.round(base * by));
                        }
                    }
                    setCustomer(p);
                    sendOffers(p, getDisplayName(), 1);
                    voice("greet");
                }
            } else {
                voice("greet");
                say(p, Talk.line(this, p, state, rep));
            }
        }
        return ActionResult.success(getWorld().isClient);
    }

    private static TradeOffer sell(Item coin, int price, ItemStack goods, int uses) {
        return new TradeOffer(new TradedItem(coin, price), goods, uses, 1, 0f);
    }

    private static TradeOffer buy(Item goods, int count, Item coin, int pay) {
        return new TradeOffer(new TradedItem(goods, count), new ItemStack(coin, pay), 8, 1, 0f);   // eight a day: nobody empties a till
    }

    private static ItemStack t(String id, int n, ItemStack otherwise) {
        return Tensura.item(id, n, otherwise);
    }

    /** What each nation's shops deal in. Tensura's goods where it is installed (ids read from tensura-fabric 2.0.1.3); the ordinary thing after each where it is not. */
    @Override
    protected void fillRecipes() {
        TradeOfferList o = getOffers();
        Item c = Tensura.coin(0), s = Tensura.coin(1), g = Tensura.coin(2);
        switch (job()) {
            case SMITH -> {
                if (faction == Faction.IRONHOLD) {   // the dwarves: the best steel in the world, at a price
                    o.add(sell(s, 2, t("low_magisteel_ingot", 2, new ItemStack(Items.IRON_INGOT, 8)), 12));
                    o.add(sell(s, 8, t("high_magisteel_ingot", 1, new ItemStack(Items.DIAMOND, 1)), 8));
                    o.add(sell(s, 20, t("mithril_ingot", 1, new ItemStack(Items.DIAMOND, 3)), 4));
                    o.add(sell(s, 12, t("low_magisteel_katana", 1, new ItemStack(Items.DIAMOND_SWORD)), 2));
                    o.add(sell(g, 1, t("pure_magisteel_ingot", 1, new ItemStack(Items.NETHERITE_SCRAP, 2)), 2));
                    o.add(sell(s, 6, new ItemStack(Items.IRON_CHESTPLATE), 3));
                    o.add(buy(Items.RAW_IRON, 16, c, 30));
                    o.add(buy(Items.COAL, 24, c, 20));
                } else if (faction == Faction.FEDERATION) {   // the federation: what monsters make of monsters
                    o.add(sell(s, 1, t("iron_katana", 1, new ItemStack(Items.IRON_SWORD)), 4));
                    o.add(sell(c, 40, t("kunai", 8, new ItemStack(Items.ARROW, 16)), 8));
                    o.add(sell(s, 3, t("monster_leather_chestplate_d", 1, new ItemStack(Items.LEATHER_CHESTPLATE)), 3));
                    o.add(sell(s, 6, t("monster_leather_chestplate_c", 1, new ItemStack(Items.CHAINMAIL_CHESTPLATE)), 2));
                    o.add(buy(t("monster_leather_d", 1, new ItemStack(Items.LEATHER)).getItem(), 4, c, 40));
                    o.add(buy(t("spider_fang", 1, new ItemStack(Items.SPIDER_EYE)).getItem(), 4, c, 30));
                } else {
                    o.add(sell(c, 60, new ItemStack(Items.IRON_SWORD), 4));
                    o.add(sell(c, 50, new ItemStack(Items.SHIELD), 4));
                    o.add(sell(c, 80, new ItemStack(Items.IRON_PICKAXE), 4));
                    o.add(sell(s, 2, new ItemStack(Items.IRON_CHESTPLATE), 2));
                    o.add(buy(Items.IRON_INGOT, 8, c, 30));
                }
            }
            case MERCHANT -> {
                if (faction == Faction.FEDERATION) {
                    o.add(sell(c, 30, t("cooked_spear_toro_meat", 6, new ItemStack(Items.COOKED_COD, 8)), 12));
                    o.add(sell(c, 60, t("hipokute_seeds", 4, new ItemStack(Items.WHEAT_SEEDS, 16)), 8));
                    o.add(sell(s, 2, t("hell_moth_silk", 4, new ItemStack(Items.STRING, 16)), 6));
                    o.add(sell(s, 4, t("magic_stone", 2, new ItemStack(Items.AMETHYST_SHARD, 8)), 6));
                    o.add(sell(c, 20, new ItemStack(Items.CHERRY_SAPLING, 2), 8));
                    o.add(buy(Items.HONEY_BOTTLE, 4, c, 30));
                } else if (faction == Faction.IRONHOLD) {
                    o.add(sell(s, 3, t("magic_ore_shard", 4, new ItemStack(Items.AMETHYST_SHARD, 8)), 8));
                    o.add(sell(s, 5, new ItemStack(Items.DIAMOND, 1), 6));
                    o.add(sell(c, 40, new ItemStack(Items.TNT, 2), 6));
                    o.add(sell(c, 20, new ItemStack(Items.RAIL, 16), 8));
                    o.add(buy(Items.GOLD_INGOT, 4, s, 1));
                } else {   // Brightmoor: supplies for the road
                    o.add(sell(c, 10, new ItemStack(Items.BREAD, 6), 16));
                    o.add(sell(c, 15, new ItemStack(Items.TORCH, 24), 16));
                    o.add(sell(c, 20, new ItemStack(Items.ARROW, 24), 12));
                    o.add(sell(c, 60, new ItemStack(Items.MAP), 4));
                    o.add(sell(s, 1, new ItemStack(Items.SADDLE), 2));
                    o.add(sell(c, 80, t("low_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.HEALING)), 8));
                    o.add(buy(Items.LEATHER, 6, c, 25));
                    o.add(buy(Items.STRING, 12, c, 20));
                }
            }
            case INNKEEPER -> {
                o.add(sell(c, 8, new ItemStack(Items.COOKED_BEEF, 4), 16));
                o.add(sell(c, 6, new ItemStack(Items.BAKED_POTATO, 6), 16));
                o.add(sell(c, 12, new ItemStack(Items.PUMPKIN_PIE, 2), 12));
                o.add(sell(c, 15, new ItemStack(Items.HONEY_BOTTLE, 1), 12));
                o.add(sell(c, 25, new ItemStack(Items.CAKE), 3));
            }
            case FARMER -> {
                o.add(buy(Items.WHEAT, 20, c, 15));
                o.add(buy(Items.CARROT, 20, c, 15));
                o.add(buy(Items.POTATO, 20, c, 15));
                o.add(sell(c, 6, new ItemStack(Items.BREAD, 4), 16));
                o.add(sell(c, 20, t("hipokute_seeds", 2, new ItemStack(Items.BEETROOT_SEEDS, 8)), 8));
                o.add(sell(c, 30, new ItemStack(Items.HAY_BLOCK, 4), 8));
            }
            case HEALER -> {
                o.add(sell(c, 60, t("low_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.HEALING)), 12));
                o.add(sell(s, 3, t("high_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.STRONG_HEALING)), 6));
                o.add(sell(s, 12, t("full_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.STRONG_REGENERATION)), 2));
                o.add(buy(t("hipokute_grass", 1, new ItemStack(Items.SWEET_BERRIES)).getItem(), 12, c, 40));
            }
            default -> {
            }
        }
    }

    @Override
    protected void afterUsing(TradeOffer offer) {
        if (getCustomer() instanceof ServerPlayerEntity p && random.nextInt(4) == 0) {   // custom is remembered, slowly
            WorldState state = WorldState.of(p.getServer());
            if (state.standing(p, faction) < 30) {
                state.esteem(p, faction, 1, "honest trade");
            }
        }
    }

    @Override
    public boolean isLeveledMerchant() {
        return false;
    }

    // ---- danger ----

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (age < safeUntil) {
            return false;
        }
        ServerPlayerEntity by = source.getAttacker() instanceof ServerPlayerEntity p && !p.isCreative() ? p : null;
        if (getType() == LivingWorld.LEADER && !LivingWorld.settings().leadersCanDie && amount >= getHealth() && !source.isOf(net.minecraft.entity.damage.DamageTypes.GENERIC_KILL)
                && !source.isOf(net.minecraft.entity.damage.DamageTypes.OUT_OF_WORLD)) {
            // The head of a nation is not cut down in the street: brought to the brink, they break off and are gone to their guard.
            setHealth(getMaxHealth());
            safeUntil = age + 600;
            setTarget(null);
            if (getWorld() instanceof ServerWorld sw) {
                sw.spawnParticles(ParticleTypes.CLOUD, getX(), getBodyY(0.5), getZ(), 40, 0.4, 0.8, 0.4, 0.05);
            }
            if (work != null) {
                refreshPositionAndAngles(work.getX() + 0.5, work.getY(), work.getZ() + 0.5, getYaw(), 0);
            }
            if (by != null) {
                say(by, "Enough. You have made your choice, and it will be remembered.");
                WorldState.of(by.getServer()).esteem(by, faction, -40, "you tried to kill " + getName().getString());
            }
            return false;
        }
        boolean hurt = super.damage(source, amount);
        if (hurt && by != null && age - lastStruck > 20) {
            lastStruck = age;
            WorldState.of(by.getServer()).esteem(by, faction, -6, "you struck " + getName().getString());
        }
        return hurt;
    }

    @Override
    public void onDeath(DamageSource source) {
        if (source.getAttacker() instanceof ServerPlayerEntity p && !p.isCreative() && getWorld() instanceof ServerWorld sw) {
            // A killing is only held against someone if somebody of that nation was there to see it.
            boolean seen = !sw.getEntitiesByClass(FolkEntity.class, getBoundingBox().expand(20), f -> f != this && f.isAlive() && f.faction == faction && (f.canSee(p) || f.squaredDistanceTo(this) < 64)).isEmpty();
            if (seen) {
                WorldState.of(p.getServer()).esteem(p, faction, -30, "the killing of " + getName().getString() + ", seen");
            }
        }
        super.onDeath(source);
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (++restock >= 24000) {   // once a game day the shelves are full again
            restock = 0;
            if (offers != null) {
                for (TradeOffer offer : offers) {
                    offer.resetUses();
                }
            }
        }
        LivingEntity target = getTarget();
        boolean now = target != null && target.isAlive();
        if (now && !fighting) {
            voice("alert");
            // A guard does not fight alone: everyone under arms nearby is called to the same enemy.
            for (FolkEntity f : getWorld().getEntitiesByClass(FolkEntity.class, getBoundingBox().expand(24, 8, 24), f -> f != this && f.soldier() && f.getTarget() == null && f.faction == faction)) {
                if (!f.beyondMe(target)) {
                    f.setTarget(target);
                }
            }
        }
        fighting = now;
        if (now && (target instanceof FolkEntity || spared(target) && !(target instanceof PlayerEntity))) {
            setTarget(null);   // a quarrel between neighbours ends there
        }
        if (look() == Look.HUMAN_MAGE) {
            caster.tick(this, target, e -> e instanceof FolkEntity || e instanceof PlayerEntity p && !outlaw(p), 7f);
        }
        if (age % 40 == 0 && getHealth() < getMaxHealth() && !now) {
            heal(soldier() ? 2f : 1f);
        }
        if (job() == Job.HEALER && age % 60 == 0 && getWorld() instanceof ServerWorld sw) {
            // The healer tends whoever nearby is hurt: her own people, and anyone her nation has come to trust.
            for (LivingEntity e : sw.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(8), e -> e.isAlive() && e.getHealth() < e.getMaxHealth()
                    && (e instanceof FolkEntity f && f.faction == faction || e instanceof ServerPlayerEntity p && WorldState.of(p.getServer()).standing(p, faction) >= 15))) {
                e.heal(4f);
                sw.spawnParticles(ParticleTypes.HEART, e.getX(), e.getBodyY(1.0), e.getZ(), 3, 0.3, 0.2, 0.3, 0);
            }
        }
    }

    @Override
    public boolean cannotDespawn() {
        return true;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("Look", look().ordinal());
        nbt.putInt("Job", job().ordinal());
        nbt.putString("Faction", faction.id);
        nbt.putInt("Temper", temper);
        nbt.putInt("Restock", restock);
        for (Object[] spot : new Object[][]{{"Home", home}, {"Work", work}, {"Meet", meet}}) {
            if (spot[1] != null) {
                nbt.putLong((String) spot[0], ((BlockPos) spot[1]).asLong());
            }
        }
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        dataTracker.set(LOOK, Math.floorMod(nbt.getInt("Look"), Look.values().length));
        dataTracker.set(JOB, Math.floorMod(nbt.getInt("Job"), Job.values().length));
        super.readCustomDataFromNbt(nbt);
        Faction f = Faction.byId(nbt.getString("Faction"));
        faction = f != null ? f : Faction.BRIGHTMOOR;
        temper = Math.floorMod(nbt.getInt("Temper"), TEMPER.length);
        restock = nbt.getInt("Restock");
        home = nbt.contains("Home") ? BlockPos.fromLong(nbt.getLong("Home")) : null;
        work = nbt.contains("Work") ? BlockPos.fromLong(nbt.getLong("Work")) : null;
        meet = nbt.contains("Meet") ? BlockPos.fromLong(nbt.getLong("Meet")) : null;
    }

    @Override
    public PassiveEntity createChild(ServerWorld world, PassiveEntity mate) {
        return null;
    }
}
