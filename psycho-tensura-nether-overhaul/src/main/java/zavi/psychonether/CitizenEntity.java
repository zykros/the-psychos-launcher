package zavi.psychonether;

import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.EscapeDangerGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtCustomerGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.StopFollowingCustomerGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.potion.Potions;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradedItem;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

/**
 * The people of the Infernal Capital: monsters who would rather trade
 * than fight. A smith, a merchant and an alchemist, who all take Demon
 * Horns as money. They fight nobody, and the demons leave them be.
 */
public class CitizenEntity extends MerchantEntity {
    private static final TrackedData<Integer> JOB = DataTracker.registerData(CitizenEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public static final String[] JOBS = {"smith", "merchant", "alchemist"};
    private int restock, lastGreeting = -400;

    public CitizenEntity(EntityType<? extends CitizenEntity> type, World world) {
        super(type, world);
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return MobEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 40).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.5).add(EntityAttributes.GENERIC_ARMOR, 6);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(JOB, 0);
    }

    public int job() {
        return Math.floorMod(dataTracker.get(JOB), JOBS.length);
    }

    public void setJob(int job) {
        dataTracker.set(JOB, Math.floorMod(job, JOBS.length));
        offers = null; // what it sells goes with its trade
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(1, new StopFollowingCustomerGoal(this));
        goalSelector.add(1, new LookAtCustomerGoal(this));
        goalSelector.add(2, new EscapeDangerGoal(this, 0.6));
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.35));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 8f));
        goalSelector.add(7, new LookAroundGoal(this));
    }

    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        if (reason != SpawnReason.STRUCTURE) {
            setJob(random.nextInt(JOBS.length));
        }
        setPersistent();
        setPositionTarget(getBlockPos(), 20); // they keep to their town
        return super.initialize(world, difficulty, reason, data);
    }

    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (isAlive() && !hasCustomer()) {
            if (!getWorld().isClient && !getOffers().isEmpty()) {
                setCustomer(player);
                sendOffers(player, getDisplayName(), 1);
                // A word of welcome, in Japanese (not every single time: a shopkeeper who never stops is a nuisance).
                net.minecraft.sound.SoundEvent hello = Sounds.person("citizen_" + JOBS[job()], "greet");
                if (hello != null && age - lastGreeting > 400) {
                    lastGreeting = age;
                    getWorld().playSound(null, getX(), getEyeY(), getZ(), hello, net.minecraft.sound.SoundCategory.VOICE, 1.2f, 1f);
                }
            }
            return ActionResult.success(getWorld().isClient);
        }
        return super.interactMob(player, hand);
    }

    private static TradeOffer sell(Item pay, int price, ItemStack goods, int uses) {
        return new TradeOffer(new TradedItem(pay, price), goods, uses, 1, 0f);
    }

    @Override
    protected void fillRecipes() {
        TradeOfferList offers = getOffers();
        Item horn = PsychoNether.DEMON_HORN;
        // What they sell is Tensura's, where the server has Tensura; the ordinary thing after each is what is sold where it has not.
        switch (job()) {
            case 0 -> {   // the smith: Tensura's metals, cheapest to dearest
                offers.add(sell(horn, 4, Goods.tensura("low_magisteel_ingot", 1, new ItemStack(Items.IRON_INGOT, 4)), 12));
                offers.add(sell(horn, 10, Goods.tensura("high_magisteel_ingot", 1, new ItemStack(Items.DIAMOND, 1)), 8));
                offers.add(sell(horn, 16, Goods.tensura("mithril_ingot", 1, new ItemStack(Items.NETHERITE_SCRAP, 1)), 6));
                offers.add(sell(horn, 22, Goods.tensura("pure_magisteel_ingot", 1, new ItemStack(Items.DIAMOND_SWORD)), 4));
                offers.add(sell(horn, 30, Goods.tensura("adamantite_ingot", 1, new ItemStack(Items.DIAMOND_CHESTPLATE)), 3));
                offers.add(sell(horn, 48, Goods.tensura("hihiirokane_ingot", 1, new ItemStack(Items.NETHERITE_INGOT)), 2));
                offers.add(sell(horn, 32, new ItemStack(PsychoNether.DEMON_CORE), 1));
                offers.add(sell(Items.GOLD_INGOT, 4, new ItemStack(PsychoNether.ABYSS_BRICKS, 16), 12));
                offers.add(new TradeOffer(new TradedItem(PsychoNether.DEMONITE, 1), new ItemStack(horn, 8), 32, 1, 0f));   // and so does the smith, who works it
            }
            case 1 -> {   // the merchant: magic crystals, food, and horns for gold
                offers.add(sell(horn, 3, Goods.tensura("low_quality_magic_crystal", 1, new ItemStack(Items.EXPERIENCE_BOTTLE, 4)), 12));
                offers.add(sell(horn, 8, Goods.tensura("medium_quality_magic_crystal", 1, new ItemStack(Items.EXPERIENCE_BOTTLE, 8)), 8));
                offers.add(sell(horn, 20, Goods.tensura("high_quality_magic_crystal", 1, new ItemStack(Items.GOLDEN_APPLE, 2)), 4));
                offers.add(sell(horn, 2, Goods.tensura("cooked_spear_toro_meat", 6, new ItemStack(Items.COOKED_PORKCHOP, 8)), 12));
                offers.add(sell(horn, 6, Goods.tensura("magic_stone", 4, new ItemStack(Items.ENDER_PEARL, 2)), 8));
                offers.add(sell(Items.GOLD_INGOT, 3, new ItemStack(PsychoNether.DEMON_LANTERN, 4), 12));
                offers.add(sell(Items.GOLD_INGOT, 2, new ItemStack(PsychoNether.SOULBLOOM, 4), 12));
                offers.add(new TradeOffer(new TradedItem(Items.GOLD_INGOT, 3), new ItemStack(horn, 1), 16, 1, 0f));
                offers.add(new TradeOffer(new TradedItem(PsychoNether.DEMONITE, 1), new ItemStack(horn, 8), 32, 1, 0f));   // the merchant buys what miners dig up
            }
            default -> {   // the alchemist: Tensura's healing and arcane potions
                offers.add(sell(horn, 3, Goods.tensura("low_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.HEALING)), 12));
                offers.add(sell(horn, 8, Goods.tensura("high_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.STRONG_HEALING)), 8));
                offers.add(sell(horn, 20, Goods.tensura("full_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.STRONG_REGENERATION)), 4));
                offers.add(sell(horn, 4, Goods.tensura("low_arcane_potion", 1, PotionContentsComponent.createStack(Items.POTION, Potions.LONG_FIRE_RESISTANCE)), 12));
                offers.add(sell(horn, 10, Goods.tensura("high_arcane_potion", 1, PotionContentsComponent.createStack(Items.SPLASH_POTION, Potions.STRONG_HARMING)), 8));
                offers.add(sell(horn, 8, new ItemStack(PsychoNether.AURA_CRYSTAL, 4), 8));
                offers.add(sell(horn, 20, new ItemStack(Items.TOTEM_OF_UNDYING), 1));
            }
        }
    }

    @Override
    protected void afterUsing(TradeOffer offer) {
    }

    @Override
    public boolean isLeveledMerchant() {
        return false;
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (++restock >= 24000) {   // once a game day the shelves are full again
            restock = 0;
            for (TradeOffer offer : getOffers()) {
                offer.resetUses();
            }
        }
    }

    @Override
    public boolean cannotDespawn() {
        return true;
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("Job", job());
        nbt.putInt("Restock", restock);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        dataTracker.set(JOB, Math.floorMod(nbt.getInt("Job"), JOBS.length));
        super.readCustomDataFromNbt(nbt);
        restock = nbt.getInt("Restock");
    }

    @Override
    public PassiveEntity createChild(ServerWorld world, PassiveEntity mate) {
        return null;
    }
}
