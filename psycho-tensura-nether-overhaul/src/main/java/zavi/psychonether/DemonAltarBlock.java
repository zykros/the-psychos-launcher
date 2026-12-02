package zavi.psychonether;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.ItemActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * The altar at the heart of an Abyssal Sanctum. Offer it a Demon Core
 * (Arch Demons, at the top of demon towers, carry them) and the Abyssal
 * Primordial answers.
 */
public class DemonAltarBlock extends Block {
    public DemonAltarBlock(Settings settings) {
        super(settings);
    }

    @Override
    protected ItemActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        boolean core = stack.isOf(PsychoNether.DEMON_CORE), sigil = stack.isOf(PsychoNether.PRIMORDIAL_SIGIL);
        if (!core && !sigil) {
            return ItemActionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (world instanceof ServerWorld server && player instanceof ServerPlayerEntity sp) {
            // A Demon Core calls one of the seven colours, whichever answers; a Primordial's Sigil calls the lord of them all.
            Rank who = sigil ? Rank.PRIMORDIAL : Rank.COLOURS[world.random.nextInt(Rank.COLOURS.length)];
            if (summon(server, pos, sp, who) && !player.isCreative()) {
                stack.decrement(1);
            }
        }
        return ItemActionResult.success(world.isClient);
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        if (!world.isClient) {
            player.sendMessage(Text.literal("The altar hungers: a Demon Core calls a Primordial, a Primordial Sigil calls their lord.").formatted(Formatting.DARK_PURPLE), true);
        }
        return ActionResult.success(world.isClient);
    }

    /** Brings a Primordial up over an altar; false (and says why) if one is already about. */
    public static boolean summon(ServerWorld world, BlockPos pos, ServerPlayerEntity by, Rank who) {
        if (world.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
            if (by != null) {
                by.sendMessage(Text.literal("Nothing answers in a peaceful world.").formatted(Formatting.GRAY), true);
            }
            return false;
        }
        if (!world.getEntitiesByClass(DemonEntity.class, new Box(pos).expand(64), d -> d.rank.kind == Rank.Kind.BOSS && d.isAlive()).isEmpty()) {
            if (by != null) {
                by.sendMessage(Text.literal("A Primordial is already here.").formatted(Formatting.DARK_PURPLE), true);
            }
            return false;
        }
        DemonEntity boss = PsychoNether.type(who).create(world);
        if (boss == null) {
            return false;
        }
        Vec3d at = Vec3d.ofBottomCenter(pos.up());
        boss.refreshPositionAndAngles(at.x, at.y, at.z, by == null ? 0 : by.getYaw() + 180, 0);
        boss.initialize(world, world.getLocalDifficulty(pos), SpawnReason.TRIGGERED, null);
        boss.rise(60);
        world.spawnEntity(boss);
        LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(world);
        if (bolt != null) {
            bolt.refreshPositionAfterTeleport(at);
            bolt.setCosmetic(true);
            world.spawnEntity(bolt);
        }
        world.spawnParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1.5, at.z, 300, 1.5, 2, 1.5, 0.2);
        world.playSound(null, pos, SoundEvents.ENTITY_WITHER_SPAWN, SoundCategory.HOSTILE, 3f, 0.6f);
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.squaredDistanceTo(at) < 64 * 64) {
                p.sendMessage(Text.literal("☠ The " + who.title + " has been called.").formatted(Formatting.DARK_PURPLE, Formatting.BOLD), false);
            }
        }
        return true;
    }
}
