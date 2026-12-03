package zavi.psychodecor;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * What a player sitting on a bench is really riding: nothing to see, standing where the seat is. It goes when its
 * rider gets up or its seat is broken, and it is never saved with the world.
 */
public class SeatEntity extends Entity {
    public SeatEntity(EntityType<?> type, World world) {
        super(type, world);
        noClip = true;
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
    }

    @Override
    public void tick() {
        super.tick();
        if (!getWorld().isClient && (getPassengerList().isEmpty()
                || !(getWorld().getBlockState(getBlockPos()).getBlock() instanceof DecorBlock seat && seat.spec.seat() >= 0))) {
            discard();
        }
    }

    @Override
    protected Vec3d getPassengerAttachmentPos(Entity passenger, EntityDimensions dimensions, float scaleFactor) {
        return Vec3d.ZERO;
    }

    @Override
    public Vec3d updatePassengerForDismount(LivingEntity passenger) {
        return new Vec3d(getX(), getBlockY() + 1.0, getZ());
    }
}
