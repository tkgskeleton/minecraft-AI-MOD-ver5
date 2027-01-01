package dev.relentlesssquad.ai.goals;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.EnumSet;

/** Finds a screened ceiling, climbs/repositions onto its underside, waits, then drops into melee range. */
public final class SpiderAmbushGoal extends Goal {
    private final SpiderEntity spider;
    private Vec3d anchor = Vec3d.ZERO;
    private Vec3d approach = Vec3d.ZERO;
    private long cooldownUntil;
    private int ticks;
    private boolean attached;

    public SpiderAmbushGoal(SpiderEntity spider) {
        this.spider = spider;
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        // A chunk unload can interrupt a running Goal; clear this Goal's persisted gravity state on reload.
        if (!attached && spider.hasNoGravity()) {
            spider.setNoGravity(false);
            spider.setClimbingWall(false);
        }
        if (!(spider.getTarget() instanceof PlayerEntity player) || !player.isAlive()) return false;
        long now = spider.getWorld().getTime();
        if (now < cooldownUntil || now % 20L != 0L) return false;
        double distance = spider.distanceTo(player);
        if (distance < 7.0 || distance > 28.0 || spider.isTouchingWater()) return false;
        Candidate candidate = findCeilingAnchor(player);
        if (candidate == null) return false;
        anchor = candidate.anchor();
        approach = candidate.approach();
        return true;
    }

    @Override
    public boolean shouldContinue() {
        if (!(spider.getTarget() instanceof PlayerEntity player) || !player.isAlive() || ticks >= 180) return false;
        if (attached) return spider.distanceTo(player) > 6.0;
        return spider.distanceTo(player) > 6.0;
    }

    @Override
    public void start() {
        ticks = 0;
        attached = false;
    }

    @Override
    public void tick() {
        ticks++;
        if (!(spider.getTarget() instanceof PlayerEntity player)) return;
        spider.getLookControl().lookAt(player, 30.0F, 30.0F);

        if (attached) {
            spider.setNoGravity(true);
            spider.setClimbingWall(true);
            spider.setVelocity(Vec3d.ZERO);
            if (spider.distanceTo(player) <= 6.0) releaseCeiling();
            return;
        }

        spider.getNavigation().startMovingTo(approach.x, approach.y, approach.z, 1.15);
        if (spider.squaredDistanceTo(approach) <= 2.4 * 2.4 && !canSee(player, spider.getEyePos())) {
            // The vertical snap is allowed only while the spider itself is fully screened.
            spider.getNavigation().stop();
            spider.setPosition(anchor.x, anchor.y, anchor.z);
            spider.setNoGravity(true);
            spider.setClimbingWall(true);
            spider.setVelocity(Vec3d.ZERO);
            attached = true;
        }
    }

    @Override
    public void stop() {
        releaseCeiling();
        spider.getNavigation().stop();
        cooldownUntil = spider.getWorld().getTime() + 120L;
    }

    private void releaseCeiling() {
        spider.setNoGravity(false);
        spider.setClimbingWall(false);
        attached = false;
    }

    private Candidate findCeilingAnchor(PlayerEntity player) {
        if (!(spider.getWorld() instanceof ServerWorld world)) return null;
        BlockPos base = player.getBlockPos();
        Candidate best = null;
        double bestScore = Double.MAX_VALUE;

        for (int i = 0; i < 32; i++) {
            double angle = i * (Math.PI / 16.0);
            int radius = 5 + (i % 7);
            int x = base.getX() + (int) Math.round(Math.cos(angle) * radius);
            int z = base.getZ() + (int) Math.round(Math.sin(angle) * radius);
            for (int y = base.getY() + 3; y <= base.getY() + 10; y++) {
                BlockPos ceiling = new BlockPos(x, y, z);
                if (!world.isChunkLoaded(new ChunkPos(ceiling).toLong())) continue;
                if (!world.getBlockState(ceiling).isSolidBlock(world, ceiling)) continue;

                double anchorY = y - spider.getHeight() - 0.03;
                Vec3d candidateAnchor = new Vec3d(x + 0.5, anchorY, z + 0.5);
                BlockPos body = BlockPos.ofFloored(candidateAnchor);
                if (!world.getBlockState(body).isAir() || !world.getBlockState(body.up()).isAir()) continue;
                if (!world.getFluidState(body).isEmpty()) continue;

                // A stable floor position beneath the selected ceiling lets vanilla navigation approach first.
                BlockPos floorFeet = new BlockPos(x, base.getY(), z);
                boolean foundApproach = false;
                Vec3d candidateApproach = Vec3d.ZERO;
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos feet = floorFeet.add(0, dy, 0);
                    if (!world.getBlockState(feet).isAir() || !world.getBlockState(feet.up()).isAir()) continue;
                    if (!world.getBlockState(feet.down()).isSolidBlock(world, feet.down())) continue;
                    if (!world.getFluidState(feet).isEmpty()) continue;
                    candidateApproach = feet.toCenterPos();
                    foundApproach = true;
                    break;
                }
                if (!foundApproach) continue;
                if (canSee(player, candidateAnchor.add(0.0, 0.25, 0.0))) continue;
                if (canSee(player, candidateApproach.add(0.0, 0.5, 0.0))) continue;

                double score = spider.squaredDistanceTo(candidateApproach) + candidateAnchor.squaredDistanceTo(player.getPos()) * 0.12;
                if (score < bestScore) {
                    bestScore = score;
                    best = new Candidate(candidateAnchor, candidateApproach);
                }
            }
        }
        return best;
    }

    private boolean canSee(PlayerEntity player, Vec3d point) {
        HitResult hit = spider.getWorld().raycast(new RaycastContext(
                player.getEyePos(), point,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                player
        ));
        return hit.getType() == HitResult.Type.MISS;
    }

    private record Candidate(Vec3d anchor, Vec3d approach) {}
}
