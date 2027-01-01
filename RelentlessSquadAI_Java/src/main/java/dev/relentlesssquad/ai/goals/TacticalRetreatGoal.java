package dev.relentlesssquad.ai.goals;

import dev.relentlesssquad.ai.SquadTags;
import dev.relentlesssquad.ai.StuckMobTracker;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/** Highest-priority movement override that carries a member to its screened retreat point. */
public final class TacticalRetreatGoal extends Goal {
    private final MobEntity mob;
    private long lastPathUpdate;

    public TacticalRetreatGoal(MobEntity mob) {
        this.mob = mob;
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        return SquadTags.isRetreating(mob) && StuckMobTracker.getRetreatPosition(mob) != null;
    }

    @Override
    public boolean shouldContinue() {
        return mob.isAlive() && SquadTags.isRetreating(mob)
                && StuckMobTracker.getRetreatPosition(mob) != null;
    }

    @Override
    public void start() {
        lastPathUpdate = mob.getWorld().getTime() - 20L;
        moveToRetreatPoint();
    }

    @Override
    public void tick() {
        Vec3d point = StuckMobTracker.getRetreatPosition(mob);
        if (point == null) return;
        if (mob.squaredDistanceTo(point) <= 3.0 * 3.0) {
            mob.getNavigation().stop();
            return;
        }
        if (mob.getWorld().getTime() - lastPathUpdate >= 20L) {
            moveToRetreatPoint();
        }
    }

    @Override
    public void stop() {
        if (!SquadTags.isRetreating(mob)) mob.getNavigation().stop();
    }

    private void moveToRetreatPoint() {
        Vec3d point = StuckMobTracker.getRetreatPosition(mob);
        if (point == null) return;
        mob.getNavigation().startMovingTo(point.x, point.y, point.z, 1.12);
        lastPathUpdate = mob.getWorld().getTime();
    }
}
