package dev.relentlesssquad.ai.goals;

import dev.relentlesssquad.ai.SquadTags;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;
import java.util.List;

/** Periodically attacks from behind, selecting the less crowded flank using allied positions. */
public final class ZombieFlankGoal extends Goal {
    private static final double START_DISTANCE_SQUARED = 8.0 * 8.0;
    private static final double ARRIVAL_DISTANCE_SQUARED = 2.6 * 2.6;

    private final ZombieEntity zombie;
    private long nextFlankAt;
    private long stopAt;
    private Vec3d destination = Vec3d.ZERO;
    private int ticks;

    public ZombieFlankGoal(ZombieEntity zombie) {
        this.zombie = zombie;
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (!zombie.isBaby() || !(zombie.getTarget() instanceof PlayerEntity player) || !player.isAlive()) return false;
        return zombie.getWorld().getTime() >= nextFlankAt
                && zombie.squaredDistanceTo(player) > START_DISTANCE_SQUARED;
    }

    @Override
    public boolean shouldContinue() {
        return zombie.getTarget() instanceof PlayerEntity player
                && player.isAlive()
                && zombie.getWorld().getTime() < stopAt
                && zombie.squaredDistanceTo(destination) > ARRIVAL_DISTANCE_SQUARED;
    }

    @Override
    public void start() {
        long now = zombie.getWorld().getTime();
        nextFlankAt = now + 100L;
        stopAt = now + 45L;
        ticks = 0;
        chooseDestination();
    }

    @Override
    public void tick() {
        ticks++;
        if (!(zombie.getTarget() instanceof PlayerEntity player)) return;
        if (zombie.getNavigation().isIdle() || ticks % 8 == 0) chooseDestination();
        zombie.getLookControl().lookAt(player, 35.0F, 35.0F);
        zombie.getNavigation().startMovingTo(destination.x, destination.y, destination.z, 1.12);
    }

    @Override
    public void stop() {
        zombie.getNavigation().stop();
    }

    private void chooseDestination() {
        if (!(zombie.getTarget() instanceof PlayerEntity player)) return;
        Vec3d look = player.getRotationVec(1.0F);
        Vec3d forward = new Vec3d(look.x, 0.0, look.z);
        if (forward.lengthSquared() < 0.001) forward = new Vec3d(0.0, 0.0, 1.0);
        forward = forward.normalize();
        Vec3d right = new Vec3d(-forward.z, 0.0, forward.x);
        Vec3d behind = player.getPos().subtract(forward.multiply(3.0));
        Vec3d leftPoint = behind.subtract(right.multiply(2.8));
        Vec3d rightPoint = behind.add(right.multiply(2.8));

        List<MobEntity> allies = zombie.getWorld().getEntitiesByClass(
                MobEntity.class, zombie.getBoundingBox().expand(18.0),
                other -> other != zombie && SquadTags.sameSquad(zombie, other)
        );
        destination = nearestAllyDistance(leftPoint, allies) >= nearestAllyDistance(rightPoint, allies)
                ? leftPoint : rightPoint;
    }

    private static double nearestAllyDistance(Vec3d point, List<MobEntity> allies) {
        double nearest = Double.MAX_VALUE;
        for (MobEntity ally : allies) nearest = Math.min(nearest, ally.squaredDistanceTo(point));
        return nearest;
    }
}
