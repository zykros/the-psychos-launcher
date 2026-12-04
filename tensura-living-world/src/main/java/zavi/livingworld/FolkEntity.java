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
        HUMAN_MERCHANT(1f, "merchant", Names.MAN, Faction.BRIGHTMOOR, 0, Job.MERCHANT), HUMAN_FARMER(0.96f, "farmer", Names.WOMAN, Faction.BRIGHTMOOR, 0, Job.FARMER),
        HUMAN_INNKEEPER(1.02f, "innkeeper", Names.MAN, Faction.BRIGHTMOOR, 0, Job.INNKEEPER), HUMAN_GUARD(1.02f, "guard", Names.MAN, Faction.BRIGHTMOOR, 1, Job.GUARD),
        HUMAN_SWORDSMAN(1f, "swordsman", Names.MAN, Faction.BRIGHTMOOR, 1, Job.ADVENTURER), HUMAN_MAGE(0.96f, "mage", Names.WOMAN, Faction.BRIGHTMOOR, 1, Job.ADVENTURER),
        HUMAN_CLERK(0.96f, "clerk", Names.WOMAN, Faction.BRIGHTMOOR, 0, Job.CLERK), GUILDMASTER(1.08f, "guildmaster", Names.MAN, Faction.BRIGHTMOOR, 2, Job.LEADER),
        GOBLIN(0.72f, "goblin", Names.GOBLIN, Faction.FEDERATION, 0, Job.MERCHANT), HOBGOBLIN_GUARD(1.02f, "hobgoblin", Names.GOBLIN, Faction.FEDERATION, 1, Job.GUARD),
        ONI_WARRIOR(1.08f, "oni_warrior", Names.ONI_MAN, Faction.FEDERATION, 1, Job.ADVENTURER), ONI_MAIDEN(0.98f, "oni_maiden", Names.ONI_WOMAN, Faction.FEDERATION, 0, Job.HEALER),
        ONI_GENERAL(1.14f, "oni_general", Names.ONI_MAN, Faction.FEDERATION, 2, Job.LEADER), ORC_WORKER(1.2f, "orc_worker", Names.ORC, Faction.FEDERATION, 0, Job.FARMER),
        LIZARDFOLK(1.06f, "lizardfolk", Names.LIZARD, Faction.FEDERATION, 1, Job.ADVENTURER), DWARF_SMITH(0.82f, "dwarf_smith", Names.DWARF, Faction.IRONHOLD, 0, Job.SMITH),
        DWARF_GUARD(0.84f, "dwarf_guard", Names.DWARF, Faction.IRONHOLD, 1, Job.GUARD), DWARF_KING(0.96f, "dwarf_king", Names.DWARF, Faction.IRONHOLD, 2, Job.LEADER),
        // (New looks go at the end: a person's look is kept with the world by its place in this list.)
        VALE_KNIGHT(1.08f, "vale_knight", Names.MAN, Faction.VALEMONT, 1, Job.GUARD), VALE_NOBLE(1.02f, "vale_noble", Names.NOBLE, Faction.VALEMONT, 0, Job.MERCHANT),
        VALE_KING(1.16f, "vale_king", Names.NOBLE, Faction.VALEMONT, 2, Job.LEADER),
        PALADIN(1.1f, "paladin", Names.CLERGY_MAN, Faction.SOLENNE, 1, Job.GUARD), PRIESTESS(0.96f, "priestess", Names.CLERGY_WOMAN, Faction.SOLENNE, 0, Job.HEALER),
        PONTIFF(1.12f, "pontiff", Names.CLERGY_MAN, Faction.SOLENNE, 2, Job.LEADER),
        ELF_WARDEN(1.06f, "elf_warden", Names.ELF, Faction.EVERGROVE, 1, Job.GUARD), ELF_MAGE(1.06f, "elf_mage", Names.ELF, Faction.EVERGROVE, 1, Job.ADVENTURER),
        ELF_LADY(1f, "elf_lady", Names.ELF_WOMAN, Faction.EVERGROVE, 0, Job.MERCHANT), ELF_EMPEROR(1.18f, "elf_emperor", Names.ELF, Faction.EVERGROVE, 2, Job.LEADER),
        BEAST_WARRIOR(1.2f, "beast_warrior", Names.BEAST, Faction.FANGMARCH, 1, Job.GUARD), BEAST_HUNTER(1.04f, "beast_hunter", Names.BEAST_WOMAN, Faction.FANGMARCH, 1, Job.ADVENTURER),
        BEAST_TRADER(0.98f, "beast_trader", Names.BEAST, Faction.FANGMARCH, 0, Job.MERCHANT), BEAST_KING(1.34f, "beast_king", Names.BEAST, Faction.FANGMARCH, 2, Job.LEADER),
        // The legends of 1.4.0 (tier 3): one of each in a world, each with its own name (see Legends).
        SWORD_SAINT(1.04f, "sword_saint", new String[]{"Ishara"}, Faction.BRIGHTMOOR, 3, Job.LEGEND), HERO(1.1f, "hero", new String[]{"Caldris"}, Faction.BRIGHTMOOR, 3, Job.LEGEND),
        SAGE(0.8f, "sage", new String[]{"Yewen"}, Faction.EVERGROVE, 3, Job.LEGEND), MASTER_SMITH(1f, "master_smith", new String[]{"Durgan"}, Faction.IRONHOLD, 3, Job.LEGEND),
        SOVEREIGN(1.2f, "sovereign", new String[]{"Vhalreth"}, Faction.FEDERATION, 3, Job.LEGEND);

        public final float scale;
        public final String voice;
        final String[] names;
        /** Where one from a spawn egg belongs: its nation, its standing (0 townsfolk, 1 under arms, 2 the head of a nation) and its usual work. */
        public final Faction nation;
        final int tier;
        final Job usual;

        Look(float scale, String voice, String[] names, Faction nation, int tier, Job usual) {
            this.scale = scale;
            this.voice = voice;
            this.names = names;
            this.nation = nation;
            this.tier = tier;
            this.usual = usual;
        }

        public String texture() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Fights with spells from a distance instead of a blade. */
        public boolean casts() {
            return this == HUMAN_MAGE || this == ELF_MAGE || this == ELF_EMPEROR || this == PONTIFF || this == SAGE;
        }
    }

    public enum Job {
        SMITH("Smith"), MERCHANT("Merchant"), INNKEEPER("Innkeeper"), FARMER("Farmer"), GUARD("Guard"), ADVENTURER("Adventurer"), CLERK("Guild Clerk"),
        HEALER("Healer"), LEADER(""), VILLAGER(""), CAPTAIN("Captain"), SOLDIER("Soldier"), LEGEND("");

        public final String title;

        Job(String title) {
            this.title = title;
        }

        public boolean fights() {
            return this == GUARD || this == ADVENTURER || this == LEADER || this == CAPTAIN || this == SOLDIER || this == LEGEND;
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
        static final String[] NOBLE = {"Lucan", "Reynard", "Hadrian", "Gervase", "Odo", "Raimund", "Sylas", "Corentin"};
        static final String[] CLERGY_MAN = {"Anselm", "Benedek", "Cyprian", "Ignace", "Matthis", "Severin", "Theron", "Ulric"};
        static final String[] CLERGY_WOMAN = {"Agnesa", "Clarimond", "Elodie", "Honora", "Liora", "Maelis", "Oriel", "Verena"};
        static final String[] ELF = {"Aelar", "Caelum", "Erevan", "Ithil", "Laethan", "Naerion", "Sorel", "Thalen", "Vaeril"};
        static final String[] ELF_WOMAN = {"Aeris", "Ellowen", "Faelyn", "Ilyana", "Lirael", "Miriel", "Nimue", "Sylwen"};
        static final String[] BEAST = {"Rako", "Garran", "Torgan", "Zuba", "Karth", "Bodo", "Harun", "Jasko", "Varg"};
        static final String[] BEAST_WOMAN = {"Asha", "Kirra", "Nyra", "Sable", "Tavi", "Zella", "Rhea", "Ukka"};
        static final String[] DWARF = {"Brannoch", "Dorin", "Kaldur", "Thrain", "Garm", "Mordek", "Bofrin", "Hildur", "Vestri", "Durik"};
    }

    private static final TrackedData<Integer> LOOK = DataTracker.registerData(FolkEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> JOB = DataTracker.registerData(FolkEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final String[] TEMPER = {"brave", "timid", "greedy", "kind", "gruff"};

    private Faction faction = Faction.BRIGHTMOOR;
    private BlockPos home, work, meet;
    private int temper, restock, lastWord = -400, lastStruck = -100;
    int safeUntil;
    /** What makes a legend a legend (null for everybody else; see Legends). */
    Legends.Mind mind;
    private boolean fighting;
    /** On the road: the party it travels with (0: none; see Travel), and whether it leads it. */
    private int journey;
    private boolean leads;
    /** Under arms in a war: one of an army on the march, or of either side at a siege (see War). Such a soldier fights the enemy's soldiers. */
    private boolean host;
    /** A guard posted by a nation that took the place in war (so that it is the one sent home if the place is taken back). */
    boolean occupier;
    /** Whether it has been through its nation's training in Tensura's skills yet, and which of those skills it came out with (see train). */
    private boolean trained;
    private int gifts, lastArt = -200;
    public static final int REGEN = 1, STRONG = 2, HARDENED = 4, ARMOURED = 8, JAMS = 16, QUICK = 32, THRIFTY = 64, WARY = 128;
    private static final String[] GIFT = {"self_regeneration", "strength", "strengthen_body", "body_armor", "magic_jamming", "chant_annulment", "mana_manipulation", "danger_sense"};
    public final Caster caster = new Caster();

    public FolkEntity(EntityType<? extends FolkEntity> type, World world) {
        super(type, world);
    }

    public static DefaultAttributeContainer.Builder attributes(int tier) {
        // tier 0: townsfolk; 1: soldiers and adventurers; 2: the heads of the nations; 3: the legends.
        return MobEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, tier == 0 ? 24 : tier == 1 ? 60 : tier == 2 ? 400 : 600)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, tier == 0 ? 2 : tier == 1 ? 8 : tier == 2 ? 22 : 26).add(EntityAttributes.GENERIC_ARMOR, tier == 0 ? 2 : tier == 1 ? 10 : tier == 2 ? 18 : 20)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, tier >= 2 ? 0.36 : 0.3).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 40)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, tier == 0 ? 0 : tier == 1 ? 0.4 : tier == 2 ? 0.9 : 1.0);
    }

    /** A person of a look and a job, of the right standing in the world for that job. */
    public static FolkEntity make(ServerWorld world, Look look, Job job, Faction faction) {
        EntityType<FolkEntity> type = job == Job.LEGEND ? LivingWorld.LEGEND : job == Job.LEADER ? LivingWorld.LEADER : job.fights() ? LivingWorld.SOLDIER : LivingWorld.FOLK;
        FolkEntity f = type.create(world);
        if (f != null) {
            f.dataTracker.set(LOOK, look.ordinal());
            f.dataTracker.set(JOB, job.ordinal());
            f.faction = faction;
            f.temper = f.random.nextInt(TEMPER.length);
            String name = look.names[f.random.nextInt(look.names.length)];
            f.setCustomName(Text.literal(job.title.isEmpty() ? name : name + ", " + job.title));
            if (job == Job.LEGEND && Legends.Legend.of(look) != null) {
                f.mind = new Legends.Mind(Legends.Legend.of(look));
            }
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

    /** Sends it out on the roads as one of a party. */
    public void journey(int party, boolean leads) {
        this.journey = party;
        this.leads = leads;
    }

    public int journey() {
        return journey;
    }

    /** Puts it under arms in a war. */
    public void enlist() {
        host = true;
    }

    public boolean underArms() {
        return host;
    }

    /**
     * Beside Tensura those under arms know their nation's skills (see Tensura.TRAINING), and a captain is four soldiers' worth of
     * magicules and aura. Tensura itself does nothing with a skill a creature merely knows, so what each one means in a fight is
     * done here: strength hits harder, a strengthened or armoured body takes less, self-regeneration heals in the fight, danger sense
     * turns a tenth of every blow, and a sorcerer's chant annulment and mana manipulation make her spells quicker and cheaper.
     */
    public void train() {
        trained = true;
        if (!soldier() || !Tensura.powers()) {
            return;
        }
        if (mind != null) {   // a legend has its own schooling, and is several times the half million EP every legend starts from
            Tensura.empower(this, mind.legend.times);
            Tensura.school(this, mind.legend.knows);
        } else {
            Tensura.train(this, faction, getType() == LivingWorld.LEADER);
        }
        if (job() == Job.CAPTAIN) {
            Tensura.empower(this, 4);
        }
        gifts = 0;
        for (int i = 0; i < GIFT.length; i++) {
            gifts |= Tensura.knows(this, GIFT[i]) ? 1 << i : 0;
        }
        gifted();
    }

    /** Ends the few seconds after a lesson or a narrow escape in which no blow counts (the tests do not wait them out). */
    public void ready() {
        safeUntil = 0;
    }

    public Legends.Mind mind() {
        return mind;
    }

    public int gifts() {
        return gifts;
    }

    void bonus(net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.attribute.EntityAttribute> attribute, String name, double by) {
        net.minecraft.entity.attribute.EntityAttributeInstance a = getAttributeInstance(attribute);
        net.minecraft.util.Identifier id = LivingWorld.id(name);
        if (a != null) {
            a.removeModifier(id);
            if (by != 0) {
                a.addPersistentModifier(new net.minecraft.entity.attribute.EntityAttributeModifier(id, by, net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADD_VALUE));
            }
        }
    }

    /** Puts what its skills are worth onto it. */
    private void gifted() {
        bonus(EntityAttributes.GENERIC_ATTACK_DAMAGE, "tensura_strength", (gifts & STRONG) != 0 ? 2 : 0);
        bonus(EntityAttributes.GENERIC_ARMOR, "tensura_body", ((gifts & HARDENED) != 0 ? 3 : 0) + ((gifts & ARMOURED) != 0 ? 5 : 0));
        bonus(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, "tensura_body", (gifts & (HARDENED | ARMOURED)) != 0 ? 0.2 : 0);
        caster.thrift = (gifts & THRIFTY) != 0 ? 0.5 : 1;
        caster.quick = (gifts & QUICK) != 0 ? 20 : 0;
    }

    /** A soldier with aura to spend puts it into a blow now and then, as Tensura's fighters do with their arts: 150 aura for half as much again. */
    @Override
    public boolean tryAttack(net.minecraft.entity.Entity target) {
        Boolean lesson = mind == null ? null : mind.strike(this, target);
        if (lesson != null) {
            return lesson;   // (a blow in a lesson is measured, not dealt)
        }
        boolean art = soldier() && age - lastArt >= 100 && target instanceof LivingEntity && Tensura.exert(this, 150);
        if (art) {
            lastArt = age;
            bonus(EntityAttributes.GENERIC_ATTACK_DAMAGE, "tensura_art", getAttributeBaseValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * 0.5);
        }
        try {
            boolean hit = super.tryAttack(target);
            if (art && hit && getWorld() instanceof ServerWorld sw) {
                sw.spawnParticles(ParticleTypes.CRIT, target.getX(), target.getBodyY(0.6), target.getZ(), 14, 0.3, 0.4, 0.3, 0.3);
                sw.spawnParticles(ParticleTypes.ENCHANTED_HIT, target.getX(), target.getBodyY(0.6), target.getZ(), 8, 0.3, 0.4, 0.3, 0.2);
            }
            return hit;
        } finally {
            if (art) {
                bonus(EntityAttributes.GENERIC_ATTACK_DAMAGE, "tensura_art", 0);
            }
        }
    }

    /** A guard of a place that has changed hands is replaced by one of the new holder's. */
    void replacedBy(Faction holder) {
        Look look = Travel.SWORD[holder.ordinal()];
        if (look == null) {
            return;
        }
        faction = holder;
        dataTracker.set(LOOK, look.ordinal());
        setCustomName(Text.literal(look.names[random.nextInt(look.names.length)] + ", " + job().title));
        setTarget(null);
        trained = false;   // another nation's man, with another nation's training
    }

    BlockPos post() {
        return work != null ? work : getBlockPos();
    }

    /** On the road: the leader follows the road, the others follow the leader. */
    class Journey extends Goal {
        private int wait;

        Journey() {
            setControls(EnumSet.of(Control.MOVE));
        }

        @Override
        public boolean canStart() {
            return journey != 0 && getTarget() == null && !hasCustomer();
        }

        @Override
        public void tick() {
            if (--wait > 0 || getServer() == null) {
                return;
            }
            wait = 5;
            WorldState state = WorldState.of(getServer());
            Travel.Party party = Travel.party(state, journey);
            double[] to = party == null ? null : Travel.next(FolkEntity.this, party, leads, state);
            if (to == null) {
                getNavigation().stop();
            } else {
                getNavigation().startMovingTo(to[0], to[1], to[2], to[3]);
            }
        }
    }

    private boolean soldier() {
        return getType() != LivingWorld.FOLK;
    }

    /** How strong it knows itself to be, in the same measure as Tensura's EP. */
    double power() {
        return getType() == LivingWorld.LEGEND ? 2000000 : getType() == LivingWorld.LEADER ? 250000 : soldier() ? 6000 : 800;
    }

    /** Something no sane guard picks a fight with: far beyond it. (Without Tensura nothing reads as such.) */
    boolean beyondMe(LivingEntity e) {
        return Tensura.ep(e) > power() * 8;
    }

    /** Tensura's livestock and mounts kept in our places: never a guard's enemy, whatever the settings file says. */
    private static final java.util.Set<String> KEPT = java.util.Set.of("tensura:cattledeer", "tensura:hover_lizard", "tensura:pegasus", "tensura:unicorn", "tensura:winged_cat");

    static boolean spared(LivingEntity e) {
        return e instanceof FolkEntity || KEPT.contains(Registries.ENTITY_TYPE.getId(e.getType()).toString()) || LivingWorld.settings().guardsSpare.contains(Registries.ENTITY_TYPE.getId(e.getType()).toString());
    }

    /** A soldier of a nation at war with this one's, where at least one of the two is in the field for that war. Townsfolk are nobody's enemy. */
    boolean foe(LivingEntity e) {
        return e instanceof FolkEntity f && f.faction != faction && (host || f.host) && soldier() && f.soldier() && f.isAlive() && getServer() != null
                && War.atWar(WorldState.of(getServer()), faction, f.faction);
    }

    boolean enemy(LivingEntity e) {
        if (foe(e)) {
            return true;
        }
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
        return e == getTarget() && getType() != LivingWorld.LEADER && mind == null && getHealth() < getMaxHealth() * (temper == 0 ? 0.15f : 0.3f) || enemy(e) && beyondMe(e);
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
                    return !look().casts() && super.canStart();
                }
            });
            targetSelector.add(1, new RevengeGoal(this).setGroupRevenge());
            targetSelector.add(2, new ActiveTargetGoal<>(this, MobEntity.class, 5, true, false, e -> enemy(e) && !beyondMe(e) && (mind == null || mind.hunts())));
            targetSelector.add(3, new ActiveTargetGoal<>(this, PlayerEntity.class, 10, true, false, e -> mind == null && outlaw(e)));
        }
        goalSelector.add(3, new Journey());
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
        if (job() == Job.GUARD || job() == Job.LEADER || job() == Job.LEGEND) {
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
            int tier = getType() == LivingWorld.LEGEND ? 3 : getType() == LivingWorld.LEADER ? 2 : getType() == LivingWorld.SOLDIER ? 1 : 0;
            List<Look> fits = new java.util.ArrayList<>();
            for (Look l : Look.values()) {
                if (l.tier == tier) {
                    fits.add(l);
                }
            }
            Look look = fits.get(random.nextInt(fits.size()));
            Job job = look.usual;
            dataTracker.set(LOOK, look.ordinal());
            dataTracker.set(JOB, job.ordinal());
            faction = look.nation;
            temper = random.nextInt(TEMPER.length);
            String name = look.names[random.nextInt(look.names.length)];
            setCustomName(Text.literal(job.title.isEmpty() ? name : name + ", " + job.title));
        }
        setPersistent();
        return super.initialize(world, difficulty, reason, data);
    }

    // ---- meeting a player ----

    void say(PlayerEntity to, String line) {
        to.sendMessage(Text.literal("<" + getName().getString() + "> ").formatted(Formatting.YELLOW).append(Text.literal(line).formatted(Formatting.WHITE)), false);
    }

    /** Said whatever was last said, and however lately (a legend's few words at the moments that matter). */
    void shout(String moment) {
        lastWord = -400;
        voice(moment);
    }

    void voice(String moment) {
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
            if (mind != null) {
                mind.talk(this, p);
                return ActionResult.success(getWorld().isClient);
            }
            if (War.fed(this, p, state)) {
                return ActionResult.success(getWorld().isClient);
            }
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
        if (look() == Look.MASTER_SMITH) {
            Legends.forge(this, o);
            return;
        }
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
                } else if (faction == Faction.VALEMONT) {   // Valemont: arms for an army
                    o.add(sell(s, 1, t("iron_long_sword", 1, new ItemStack(Items.IRON_SWORD)), 4));
                    o.add(sell(s, 2, t("iron_great_sword", 1, new ItemStack(Items.IRON_AXE)), 3));
                    o.add(sell(s, 14, t("low_magisteel_long_sword", 1, new ItemStack(Items.DIAMOND_SWORD)), 2));
                    o.add(sell(s, 3, t("war_bow", 1, new ItemStack(Items.CROSSBOW)), 3));
                    o.add(sell(c, 50, new ItemStack(Items.SHIELD), 4));
                    o.add(sell(s, 2, new ItemStack(Items.IRON_CHESTPLATE), 3));
                    o.add(buy(Items.IRON_INGOT, 8, c, 30));
                } else if (faction == Faction.SOLENNE) {   // Solenne: silver, which the unclean cannot abide
                    o.add(sell(s, 4, t("silver_sword", 1, new ItemStack(Items.IRON_SWORD)), 3));
                    o.add(sell(s, 5, t("silver_long_sword", 1, new ItemStack(Items.GOLDEN_SWORD)), 3));
                    o.add(sell(s, 9, t("silver_chestplate", 1, new ItemStack(Items.IRON_CHESTPLATE)), 2));
                    o.add(sell(s, 6, t("silver_helmet", 1, new ItemStack(Items.IRON_HELMET)), 2));
                    o.add(sell(s, 2, t("silver_ingot", 2, new ItemStack(Items.IRON_INGOT, 6)), 8));
                    o.add(buy(t("raw_silver", 1, new ItemStack(Items.RAW_IRON)).getItem(), 8, c, 60));
                } else if (faction == Faction.EVERGROVE) {   // the elves: bows, and a blade of mithril for whoever can pay
                    o.add(sell(c, 80, t("short_bow", 1, new ItemStack(Items.BOW)), 4));
                    o.add(sell(s, 3, t("long_bow", 1, new ItemStack(Items.BOW)), 3));
                    o.add(sell(s, 2, t("invisible_arrow", 8, new ItemStack(Items.SPECTRAL_ARROW, 8)), 8));
                    o.add(sell(c, 20, new ItemStack(Items.ARROW, 32), 12));
                    o.add(sell(g, 1, t("mithril_short_sword", 1, new ItemStack(Items.DIAMOND_SWORD)), 1));
                    o.add(buy(Items.STRING, 12, c, 25));
                    o.add(buy(Items.FEATHER, 16, c, 20));
                } else if (faction == Faction.FANGMARCH) {   // the beastfolk: what the hunt gives
                    o.add(sell(c, 70, t("iron_spear", 1, new ItemStack(Items.IRON_SWORD)), 4));
                    o.add(sell(s, 3, t("beast_horn_spear", 1, new ItemStack(Items.TRIDENT)), 2));
                    o.add(sell(s, 9, t("monster_leather_chestplate_b", 1, new ItemStack(Items.DIAMOND_CHESTPLATE)), 2));
                    o.add(sell(s, 2, t("monster_leather_c", 2, new ItemStack(Items.LEATHER, 8)), 6));
                    o.add(buy(t("beast_horn", 1, new ItemStack(Items.BONE)).getItem(), 2, c, 60));
                    o.add(buy(t("blade_tiger_tail", 1, new ItemStack(Items.RABBIT_HIDE)).getItem(), 1, s, 1));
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
                } else if (faction == Faction.VALEMONT) {   // Valemont: luxuries, for those who can afford them
                    o.add(sell(s, 2, new ItemStack(Items.GOLDEN_APPLE), 4));
                    o.add(sell(s, 1, new ItemStack(Items.NAME_TAG), 4));
                    o.add(sell(s, 1, new ItemStack(Items.SADDLE), 2));
                    o.add(sell(s, 4, new ItemStack(Items.DIAMOND_HORSE_ARMOR), 1));
                    o.add(sell(s, 5, t("pouch_d", 1, new ItemStack(Items.BUNDLE)), 2));
                    o.add(sell(c, 40, new ItemStack(Items.PAINTING, 2), 6));
                    o.add(buy(Items.GOLD_INGOT, 4, s, 1));
                    o.add(buy(Items.EMERALD, 4, s, 1));
                } else if (faction == Faction.SOLENNE) {   // Solenne: what pilgrims come for
                    o.add(sell(s, 2, t("silver_apple", 1, new ItemStack(Items.GOLDEN_APPLE)), 6));
                    o.add(sell(c, 30, t("magic_bottle", 4, new ItemStack(Items.GLASS_BOTTLE, 8)), 8));
                    o.add(sell(c, 20, new ItemStack(Items.CANDLE, 8), 12));
                    o.add(sell(c, 40, new ItemStack(Items.BOOK, 3), 8));
                    o.add(sell(c, 10, new ItemStack(Items.BREAD, 6), 16));
                    o.add(buy(Items.HONEYCOMB, 6, c, 30));
                } else if (faction == Faction.EVERGROVE) {   // the elves: the tools of sorcery
                    o.add(sell(s, 4, t("low_magic_staff", 1, new ItemStack(Items.BLAZE_ROD, 2)), 3));
                    o.add(sell(s, 16, t("medium_magic_staff", 1, new ItemStack(Items.END_ROD, 4)), 1));
                    o.add(sell(c, 70, t("low_arcane_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.SWIFTNESS)), 10));
                    o.add(sell(s, 4, t("medium_arcane_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.STRONG_SWIFTNESS)), 5));
                    o.add(sell(s, 3, t("low_quality_magic_crystal", 1, new ItemStack(Items.AMETHYST_SHARD, 6)), 6));
                    o.add(sell(s, 10, t("medium_quality_magic_crystal", 1, new ItemStack(Items.LAPIS_BLOCK, 2)), 3));
                    o.add(sell(s, 5, t("unbound_tome", 1, new ItemStack(Items.BOOK, 6)), 3));
                    o.add(sell(s, 6, t("wind_elemental_shard", 1, new ItemStack(Items.PHANTOM_MEMBRANE, 2)), 2));
                    o.add(sell(s, 6, t("water_elemental_shard", 1, new ItemStack(Items.PRISMARINE_CRYSTALS, 4)), 2));
                    o.add(buy(t("magic_stone", 1, new ItemStack(Items.LAPIS_LAZULI)).getItem(), 4, s, 1));
                } else if (faction == Faction.FANGMARCH) {   // the beastfolk: meat, hides and mounts
                    o.add(sell(c, 40, t("blade_tiger_steak", 3, new ItemStack(Items.COOKED_BEEF, 6)), 10));
                    o.add(sell(c, 25, t("cattledeer_steak", 4, new ItemStack(Items.COOKED_MUTTON, 6)), 12));
                    o.add(sell(s, 3, t("monster_saddle", 1, new ItemStack(Items.SADDLE)), 2));
                    o.add(sell(c, 50, t("giant_bat_wing", 2, new ItemStack(Items.PHANTOM_MEMBRANE)), 6));
                    o.add(sell(c, 20, new ItemStack(Items.LEAD, 2), 8));
                    o.add(buy(Items.BEEF, 10, c, 25));
                    o.add(buy(Items.LEATHER, 6, c, 30));
                    o.add(buy(Items.BONE, 16, c, 15));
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
                if (faction == Faction.FANGMARCH) {   // a herder of Tensura's cattledeer
                    o.add(sell(c, 20, t("cattledeer_beef", 4, new ItemStack(Items.BEEF, 4)), 12));
                    o.add(sell(c, 15, t("bucket_of_cattledeer_milk", 1, new ItemStack(Items.MILK_BUCKET)), 6));
                }
            }
            case HEALER -> {
                o.add(sell(c, 60, t("low_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.HEALING)), 12));
                o.add(sell(s, 3, t("high_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.STRONG_HEALING)), 6));
                o.add(sell(s, 12, t("full_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.STRONG_REGENERATION)), 2));
                o.add(buy(t("hipokute_grass", 1, new ItemStack(Items.SWEET_BERRIES)).getItem(), 12, c, 40));
                if (faction == Faction.SOLENNE) {   // the church's greatest mercy, and its dearest
                    o.add(sell(g, 2, t("revival_elixir", 1, new ItemStack(Items.TOTEM_OF_UNDYING)), 1));
                }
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
        if (mind != null) {
            Float left = mind.hurt(this, source, amount);
            if (left == null) {
                return false;
            }
            amount = left;
        }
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
        boolean hurt = super.damage(source, (gifts & WARY) != 0 ? amount * 0.9f : amount);
        if (hurt && by != null && age - lastStruck > 20 && !host && (mind == null || !mind.duelling(by))) {   // (what striking a soldier in a battle costs is War's to say)
            lastStruck = age;
            WorldState.of(by.getServer()).esteem(by, faction, -6, "you struck " + getName().getString());
        }
        return hurt;
    }

    @Override
    public void onDeath(DamageSource source) {
        if (source.getAttacker() instanceof ServerPlayerEntity p && !p.isCreative() && getWorld() instanceof ServerWorld sw && !host) {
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
        if (!trained && age > 5) {
            train();
        }
        if (mind != null) {
            mind.tick(this);
        }
        if ((gifts & REGEN) != 0 && age % 40 == 20 && getHealth() < getMaxHealth()) {
            heal(1f);   // Tensura's self-regeneration: wounds close even in the thick of it
        }
        if (look().casts() && age % 20 == 0) {
            // A paladin's magic jamming makes an enemy sorcerer near him pay double for every spell.
            caster.jammed = Tensura.powers() && !getWorld().getEntitiesByClass(FolkEntity.class, getBoundingBox().expand(10, 4, 10), f -> (f.gifts & JAMS) != 0 && f.foe(this)).isEmpty();
        }
        LivingEntity target = getTarget();
        boolean now = target != null && target.isAlive();
        if (now && !fighting) {
            voice(host ? "war" : "alert");
            // A guard does not fight alone: everyone under arms nearby is called to the same enemy.
            for (FolkEntity f : getWorld().getEntitiesByClass(FolkEntity.class, getBoundingBox().expand(24, 8, 24), f -> f != this && f.soldier() && f.getTarget() == null && f.faction == faction)) {
                if (!f.beyondMe(target)) {
                    f.setTarget(target);
                }
            }
        }
        fighting = now;
        if ((journey != 0 || host || getType() == LivingWorld.LEGEND) && age % 100 == 50 && !Travel.LIVE.contains(getUuid())) {
            discard();   // its party, or its battle, is gone (see Travel and War)
            return;
        }
        if (journey == 0 && !host && mind == null && (age + getId()) % 200 == 0 && getServer() != null && War.muster(this, WorldState.of(getServer()))) {
            return;   // gone into exile
        }
        if (now && !foe(target) && (target instanceof FolkEntity || spared(target) && !(target instanceof PlayerEntity))) {
            setTarget(null);   // a quarrel between neighbours ends there
        }
        if (look().casts()) {
            caster.tick(this, target, e -> e instanceof FolkEntity && !foe(e) || e instanceof PlayerEntity p && !outlaw(p), 7f);
        }
        if (age % 40 == 0 && getHealth() < getMaxHealth() && !now) {
            heal(soldier() ? 2f : 1f);
        }
        if (age % 100 == 0 && !now && soldier()) {
            Tensura.restore(this, 0.05);   // at rest, magicules and aura gather again
        }
        if (job() == Job.HEALER && age % 60 == 0 && getWorld() instanceof ServerWorld sw) {
            // The healer tends whoever nearby is hurt: her own people, and anyone her nation has come to trust.
            for (LivingEntity e : sw.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(8), e -> e.isAlive() && e.getHealth() < e.getMaxHealth()
                    && (e instanceof FolkEntity f && f.faction == faction || e instanceof ServerPlayerEntity p && WorldState.of(p.getServer()).standing(p, faction) >= 15))) {
                e.heal(4f);
                sw.spawnParticles(ParticleTypes.HEART, e.getX(), e.getBodyY(1.0), e.getZ(), 3, 0.3, 0.2, 0.3, 0);
            }
            // And, beside Tensura, gives back a little of the magicules and aura of those her nation trusts.
            for (ServerPlayerEntity p : sw.getEntitiesByClass(ServerPlayerEntity.class, getBoundingBox().expand(8), p -> p.isAlive() && !p.isSpectator()
                    && WorldState.of(p.getServer()).standing(p, faction) >= 15)) {
                if (Tensura.restore(p, 0.04)) {
                    sw.spawnParticles(ParticleTypes.ENCHANT, p.getX(), p.getBodyY(0.8), p.getZ(), 6, 0.3, 0.4, 0.3, 0.2);
                }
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
        nbt.putInt("Journey", journey);
        nbt.putBoolean("Leads", leads);
        nbt.putBoolean("Host", host);
        nbt.putBoolean("Occupier", occupier);
        nbt.putBoolean("Trained", trained);
        nbt.putInt("Gifts", gifts);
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
        journey = nbt.getInt("Journey");
        leads = nbt.getBoolean("Leads");
        host = nbt.getBoolean("Host");
        occupier = nbt.getBoolean("Occupier");
        trained = nbt.getBoolean("Trained");
        gifts = nbt.getInt("Gifts");
        caster.thrift = (gifts & THRIFTY) != 0 ? 0.5 : 1;
        caster.quick = (gifts & QUICK) != 0 ? 20 : 0;
        home = nbt.contains("Home") ? BlockPos.fromLong(nbt.getLong("Home")) : null;
        work = nbt.contains("Work") ? BlockPos.fromLong(nbt.getLong("Work")) : null;
        meet = nbt.contains("Meet") ? BlockPos.fromLong(nbt.getLong("Meet")) : null;
    }

    @Override
    public PassiveEntity createChild(ServerWorld world, PassiveEntity mate) {
        return null;
    }
}
