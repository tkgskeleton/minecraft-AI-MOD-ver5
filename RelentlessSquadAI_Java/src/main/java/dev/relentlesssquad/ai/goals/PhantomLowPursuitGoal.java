package dev.relentlesssquad.ai.goals;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.player.PlayerEntity;

import java.util.EnumSet;

/** Closes long distance at player height, then yields to the vanilla swoop/attack goals. */
public final class PhantomLowPursuitGoal extends Goal {
    private final PhantomEntity phantom;

    public PhantomLowPursuitGoal(PhantomEntity phantom) {
        this.phantom = phantom;
        setControls(EnumSet.of(Control.MOVE));
    }

    @Override
    public boolean canStart() {
        return phantom.getTarget() instanceof PlayerEntity player
                && player.isAlive()
                && phantom.squaredDistanceTo(player) > 11.0 * 11.0;
    }

    @Override
    public boolean shouldContinue() {
        return phantom.getTarget() instanceof PlayerEntity player
                && player.isAlive()
                && phantom.squaredDistanceTo(player) > 8.0 * 8.0;
    }

    @Override
    public void tick() {
        if (phantom.getTarget() instanceof PlayerEntity player) {
            phantom.getLookControl().lookAt(player, 45.0F, 45.0F);
            phantom.getMoveControl().moveTo(player.getX(), player.getY() + 2.4, player.getZ(), 1.0);
        }
    }
}
