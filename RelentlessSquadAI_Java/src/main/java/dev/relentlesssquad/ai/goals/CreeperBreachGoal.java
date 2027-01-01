package dev.relentlesssquad.ai.goals;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.RaycastContext;

import java.util.EnumSet;

/** Uses the actual vanilla fuse and explosion to breach a wall separating the creeper from its owner. */
public final class CreeperBreachGoal extends Goal {
    private final CreeperEntity creeper;
    private long startedAt;

    public CreeperBreachGoal(CreeperEntity creeper) {
        this.creeper = creeper;
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        return !creeper.isIgnited() && mobGriefingEnabled() && findObstruction() != null;
    }

    @Override
    public boolean shouldContinue() {
        return creeper.isAlive()
                && creeper.getWorld().getTime() - startedAt < 240L
                && (creeper.isIgnited() || findObstruction() != null);
    }

    @Override
    public void start() {
        startedAt = creeper.getWorld().getTime();
    }

    @Override
    public void tick() {
        if (creeper.isIgnited()) return; // Never interrupt the real vanilla fuse after it has started.
        if (!(creeper.getTarget() instanceof PlayerEntity player) || !player.isAlive()) return;

        BlockHitResult wall = findObstruction();
        if (wall == null) {
            creeper.setFuseSpeed(-1);
            creeper.getNavigation().stop();
            return;
        }

        BlockPos stagingBlock = wall.getBlockPos().offset(wall.getSide());
        Vec3d stagingPoint = stagingBlock.toCenterPos();
        creeper.getLookControl().lookAt(player, 35.0F, 35.0F);

        if (creeper.squaredDistanceTo(stagingPoint) > 4.0) {
            creeper.setFuseSpeed(-1);
            creeper.getNavigation().startMovingTo(stagingPoint.x, stagingPoint.y, stagingPoint.z, 1.0);
        } else {
            // Friendly-fire damage is cancelled by LivingEntityDamageMixin, so allies cannot stall the breach.
            creeper.getNavigation().stop();
            creeper.setFuseSpeed(1);
            creeper.ignite();
        }
    }

    @Override
    public void stop() {
        if (!creeper.isIgnited()) creeper.setFuseSpeed(-1);
        creeper.getNavigation().stop();
    }

    private boolean mobGriefingEnabled() {
        return creeper.getWorld().getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
    }

    private BlockHitResult findObstruction() {
        if (!(creeper.getTarget() instanceof PlayerEntity player) || !player.isAlive()) return null;
        if (creeper.squaredDistanceTo(player) > 42.0 * 42.0) return null;

        Vec3d start = creeper.getEyePos();
        Vec3d[] targets = {
                player.getEyePos(),
                player.getPos().add(0.0, 0.9, 0.0),
                player.getPos().add(0.0, 0.2, 0.0)
        };
        BlockHitResult best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Vec3d end : targets) {
            BlockHitResult hit = creeper.getWorld().raycast(new RaycastContext(
                    start, end,
                    RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE,
                    creeper
            ));
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            var state = creeper.getWorld().getBlockState(hit.getBlockPos());
            // Breach any solid, destructible obstruction along the approach line, not only player-built blocks.
            // Exclude obsidian-class and stronger blocks that a vanilla creeper explosion cannot clear.
            if (!state.isSolidBlock(creeper.getWorld(), hit.getBlockPos())
                    || state.getBlock().getBlastResistance() >= 1200.0F) continue;
            double distance = start.squaredDistanceTo(hit.getPos());
            if (distance < bestDistance) {
                best = hit;
                bestDistance = distance;
            }
        }
        return best;
    }
}
