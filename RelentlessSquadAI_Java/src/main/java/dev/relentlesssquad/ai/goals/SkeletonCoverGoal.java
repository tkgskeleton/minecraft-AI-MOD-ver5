package dev.relentlesssquad.ai.goals;

import dev.relentlesssquad.ai.SquadTags;
import dev.relentlesssquad.ai.TacticalSpeed;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.server.world.ServerWorld;

import java.util.EnumSet;
import java.util.List;

/** When exposed, the skeleton relocates to a screened firing position, then resumes vanilla shooting. */
public final class SkeletonCoverGoal extends Goal {
    private final SkeletonEntity skeleton;
    private Vec3d cover = Vec3d.ZERO;
    private long cooldownUntil;
    private long nextScanAt;
    private int ticks;

    public SkeletonCoverGoal(SkeletonEntity skeleton) {
        this.skeleton = skeleton;
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (!(skeleton.getTarget() instanceof PlayerEntity player) || !player.isAlive()) return false;
        long now = skeleton.getWorld().getTime();
        if (now < cooldownUntil || now < nextScanAt || skeleton.distanceTo(player) < 7.0 || skeleton.distanceTo(player) > 30.0) return false;
        if (!canSee(player, skeleton.getEyePos())) return false;
        Vec3d candidate = findCover(player);
        if (candidate == null) { nextScanAt = now + 40L; return false; }
        nextScanAt = now + 40L;
        cover = candidate;
        return skeleton.squaredDistanceTo(cover) > 3.0 * 3.0;
    }

    @Override
    public boolean shouldContinue() {
        return ticks < 65 && skeleton.getTarget() instanceof PlayerEntity player && player.isAlive()
                && skeleton.squaredDistanceTo(cover) > 2.0 * 2.0;
    }

    @Override
    public void start() {
        ticks = 0;
        // Speed is applied only for the repositioning phase, never while firing.
        TacticalSpeed.apply(skeleton, TacticalSpeed.SKELETON_REPOSITION, 0.18);
    }

    @Override
    public void tick() {
        ticks++;
        if (skeleton.getTarget() instanceof PlayerEntity player) {
            skeleton.getLookControl().lookAt(player, 30.0F, 30.0F);
            skeleton.getNavigation().startMovingTo(cover.x, cover.y, cover.z, 1.0);
        }
    }

    @Override
    public void stop() {
        skeleton.getNavigation().stop();
        TacticalSpeed.remove(skeleton, TacticalSpeed.SKELETON_REPOSITION);
        cooldownUntil = skeleton.getWorld().getTime() + 80L;
    }

    private Vec3d findCover(PlayerEntity player) {
        if (!(skeleton.getWorld() instanceof ServerWorld world)) return null;
        Vec3d best = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos base = player.getBlockPos();
        List<MobEntity> allies = skeleton.getWorld().getEntitiesByClass(MobEntity.class,
                skeleton.getBoundingBox().expand(20.0), other -> other != skeleton && SquadTags.sameSquad(skeleton, other));
        for (int i = 0; i < 32; i++) {
            double angle = i * (Math.PI / 16.0);
            int radius = 9 + (i % 6);
            int x = base.getX() + (int)Math.round(Math.cos(angle) * radius);
            int z = base.getZ() + (int)Math.round(Math.sin(angle) * radius);
            for (int dy = -2; dy <= 3; dy++) {
                BlockPos feet = new BlockPos(x, base.getY() + dy, z);
                if (!world.isChunkLoaded(new ChunkPos(feet).toLong())) continue;
                if (!world.getBlockState(feet).isAir() || !world.getBlockState(feet.up()).isAir()) continue;
                if (!world.getBlockState(feet.down()).isSolidBlock(world, feet.down())) continue;
                Vec3d eye = feet.toCenterPos().add(0, 0.6, 0);
                if (canSee(player, eye)) continue;
                double score = skeleton.squaredDistanceTo(eye);
                for (MobEntity ally : allies) score += Math.max(0.0, 16.0 - ally.squaredDistanceTo(eye)) * 0.35;
                if (score < bestScore) { bestScore = score; best = eye; }
            }
        }
        return best;
    }

    private boolean canSee(PlayerEntity player, Vec3d point) {
        HitResult hit = skeleton.getWorld().raycast(new RaycastContext(player.getEyePos(), point,
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player));
        return hit.getType() == HitResult.Type.MISS;
    }
}
