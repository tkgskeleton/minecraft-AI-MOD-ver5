package dev.relentlesssquad.ai.goals;

import dev.relentlesssquad.ai.TacticalSpeed;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/** Creates distance when the player closes in, then yields so vanilla potion attacks can resume. */
public final class WitchHitAndRunGoal extends Goal {
    private final WitchEntity witch;
    private Vec3d retreatPoint = Vec3d.ZERO;
    private long cooldownUntil;
    private int ticks;

    public WitchHitAndRunGoal(WitchEntity witch) {
        this.witch = witch;
        setControls(EnumSet.of(Control.MOVE));
    }

    @Override
    public boolean canStart() {
        if (!(witch.getTarget() instanceof PlayerEntity player) || !player.isAlive()) return false;
        if (witch.getWorld().getTime() < cooldownUntil || witch.distanceTo(player) > 7.0) return false;
        Vec3d away = witch.getPos().subtract(player.getPos());
        away = new Vec3d(away.x, 0.0, away.z);
        if (away.lengthSquared() < 0.001) away = new Vec3d(1.0, 0.0, 0.0);
        retreatPoint = witch.getPos().add(away.normalize().multiply(9.0));
        return true;
    }

    @Override
    public boolean shouldContinue() {
        return ticks < 50 && witch.getTarget() instanceof PlayerEntity player && player.isAlive()
                && witch.distanceTo(player) < 10.5;
    }

    @Override
    public void start() {
        ticks = 0;
        TacticalSpeed.apply(witch, TacticalSpeed.WITCH_RETREAT, 0.24);
    }

    @Override
    public void tick() {
        ticks++;
        if (!(witch.getTarget() instanceof PlayerEntity player)) return;
        Vec3d away = witch.getPos().subtract(player.getPos());
        away = new Vec3d(away.x, 0.0, away.z);
        if (away.lengthSquared() > 0.001) {
            retreatPoint = witch.getPos().add(away.normalize().multiply(9.0));
        }
        witch.getLookControl().lookAt(player, 30.0F, 30.0F);
        witch.getNavigation().startMovingTo(retreatPoint.x, retreatPoint.y, retreatPoint.z, 1.0);
    }

    @Override
    public void stop() {
        witch.getNavigation().stop();
        TacticalSpeed.remove(witch, TacticalSpeed.WITCH_RETREAT);
        cooldownUntil = witch.getWorld().getTime() + 50L;
    }
}
