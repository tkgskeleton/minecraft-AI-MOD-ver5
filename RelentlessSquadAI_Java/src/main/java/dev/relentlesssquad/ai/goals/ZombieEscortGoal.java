package dev.relentlesssquad.ai.goals;

import dev.relentlesssquad.ai.SquadTags;
import dev.relentlesssquad.ai.TacticalSpeed;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

/** Adult zombies escort high-value allies or sprint to close a long gap, but stop boosting at combat range. */
public final class ZombieEscortGoal extends Goal {
    private static final double COMBAT_RANGE = 9.5;
    private final ZombieEntity zombie;
    private MobEntity protectedMember;
    private Vec3d point = Vec3d.ZERO;
    private int ticks;
    private boolean escorting;

    public ZombieEscortGoal(ZombieEntity zombie) {
        this.zombie = zombie;
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (zombie.isBaby() || !(zombie.getTarget() instanceof PlayerEntity player) || !player.isAlive()) return false;
        if (zombie.distanceTo(player) <= COMBAT_RANGE) return false;

        protectedMember = findProtectedMember();
        escorting = protectedMember != null && protectedMember.isAlive();
        if (escorting && protectedMember.distanceTo(player) <= COMBAT_RANGE) return false;
        if (escorting) updateEscortPoint(player);
        else point = player.getPos();
        return zombie.squaredDistanceTo(point) > 3.0 * 3.0;
    }

    @Override
    public boolean shouldContinue() {
        if (ticks >= 100 || !(zombie.getTarget() instanceof PlayerEntity player) || !player.isAlive()) return false;
        if (zombie.distanceTo(player) <= COMBAT_RANGE) return false;
        if (escorting && protectedMember != null && protectedMember.isAlive()) {
            // Once the player reaches the protected ally, the zombie must fight at normal speed.
            if (protectedMember.distanceTo(player) <= COMBAT_RANGE) return false;
            return zombie.squaredDistanceTo(point) > 2.4 * 2.4;
        }
        return zombie.squaredDistanceTo(player) > 2.4 * 2.4;
    }

    @Override
    public void start() {
        ticks = 0;
        TacticalSpeed.apply(zombie, TacticalSpeed.ZOMBIE_ESCORT, 0.30);
    }

    @Override
    public void tick() {
        ticks++;
        if (!(zombie.getTarget() instanceof PlayerEntity player)) return;
        if (escorting && protectedMember != null && protectedMember.isAlive()) updateEscortPoint(player);
        else point = player.getPos();
        zombie.getLookControl().lookAt(player, 35.0F, 35.0F);
        zombie.getNavigation().startMovingTo(point.x, point.y, point.z, 1.0);
    }

    @Override
    public void stop() {
        zombie.getNavigation().stop();
        TacticalSpeed.remove(zombie, TacticalSpeed.ZOMBIE_ESCORT);
        protectedMember = null;
        escorting = false;
    }

    private MobEntity findProtectedMember() {
        List<MobEntity> candidates = zombie.getWorld().getEntitiesByClass(
                MobEntity.class, zombie.getBoundingBox().expand(32.0),
                mob -> mob != zombie && SquadTags.sameSquad(zombie, mob)
                        && !(mob instanceof ZombieEntity)
                        && mob.isAlive()
        );
        return candidates.stream()
                .min(Comparator.comparingInt(this::protectionPriority)
                        .thenComparingDouble(zombie::squaredDistanceTo))
                .orElse(null);
    }

    private int protectionPriority(MobEntity mob) {
        if (mob instanceof WitchEntity) return 0;
        if (mob instanceof SkeletonEntity) return 1;
        if (mob instanceof EndermanEntity || mob instanceof SlimeEntity || mob instanceof PhantomEntity) return 2;
        return 3;
    }

    private void updateEscortPoint(PlayerEntity player) {
        if (protectedMember == null) return;
        Vec3d towardPlayer = player.getPos().subtract(protectedMember.getPos());
        towardPlayer = new Vec3d(towardPlayer.x, 0.0, towardPlayer.z);
        if (towardPlayer.lengthSquared() < 0.001) towardPlayer = new Vec3d(0, 0, 1);
        point = protectedMember.getPos().add(towardPlayer.normalize().multiply(2.8));
    }
}
