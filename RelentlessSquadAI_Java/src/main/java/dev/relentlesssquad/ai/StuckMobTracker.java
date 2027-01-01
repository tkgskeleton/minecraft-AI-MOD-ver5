package dev.relentlesssquad.ai;

import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Tracks ineffective routes and executes the hide -> leave -> wait part of tactical redeployment. */
public final class StuckMobTracker {
    private static final double MIN_TARGET_DISTANCE_SQUARED = 14.0 * 14.0;
    private static final long STUCK_LIMIT_TICKS = 6L * 20L;
    private static final long MAX_RETREAT_TICKS = 10L * 20L;
    private static final long HIDDEN_WAIT_TICKS = 20L;
    private static final Map<UUID, State> STATES = new HashMap<>();

    private StuckMobTracker() {}

    /** True when distance-to-player has failed to improve for six seconds outside combat range. */
    public static boolean shouldBeginRetreat(MobEntity mob, ServerPlayerEntity owner, long worldTime) {
        if (!mob.isAlive() || owner == null || SquadTags.isRetreating(mob)
                || mob instanceof CreeperEntity creeper && creeper.isIgnited()) {
            forget(mob);
            return false;
        }

        double distanceSquared = mob.squaredDistanceTo(owner);
        if (distanceSquared <= MIN_TARGET_DISTANCE_SQUARED) {
            forget(mob);
            return false;
        }

        State state = STATES.computeIfAbsent(mob.getUuid(), ignored -> new State(Double.MAX_VALUE, worldTime));
        if (distanceSquared < state.bestDistanceSquared - 1.0) {
            state.bestDistanceSquared = distanceSquared;
            state.lastProgressAt = worldTime;
            return false;
        }
        // Recent damage means this member is contributing even if its path is not shortening.
        if (worldTime - state.lastContributionAt < 160L) {
            state.lastProgressAt = worldTime;
            return false;
        }
        if (mob.getNavigation().isIdle()) {
            if (state.idleSince < 0L) state.idleSince = worldTime;
        } else {
            state.idleSince = -1L;
        }
        int nearbyAllies = mob.getWorld().getEntitiesByClass(
                MobEntity.class, mob.getBoundingBox().expand(4.0),
                other -> other != mob && SquadTags.sameSquad(mob, other) && other.isAlive()
        ).size();
        long limit = STUCK_LIMIT_TICKS - (nearbyAllies >= 3 ? 40L : 0L);
        boolean distanceStalled = worldTime - state.lastProgressAt >= limit;
        boolean pathStalled = state.idleSince >= 0L && worldTime - state.idleSince >= limit;
        return distanceStalled || pathStalled;
    }

    /** Starts a retreat toward a location that is not visible to the owner. */
    public static boolean beginRetreat(MobEntity mob, ServerPlayerEntity owner, long worldTime) {
        if (owner == null || !mob.isAlive() || SquadTags.isRetreating(mob)) return false;
        Vec3d cover = findHiddenPosition(mob, owner);
        if (cover == null) return false;

        State state = STATES.computeIfAbsent(mob.getUuid(), ignored -> new State(mob.squaredDistanceTo(owner), worldTime));
        state.retreatPosition = cover;
        state.retreatStartedAt = worldTime;
        state.hiddenSince = -1L;
        state.lastPathUpdate = worldTime;
        SquadTags.setRetreating(mob, true);
        if (mob instanceof SpiderEntity spider) {
            spider.setNoGravity(false);
            spider.setClimbingWall(false);
        }
        mob.setTarget(null);
        mob.getNavigation().stop();
        mob.getNavigation().startMovingTo(cover.x, cover.y, cover.z, 1.12);
        return true;
    }

    /** Keeps the member moving behind cover. Returns true only after it has been unseen and waited. */
    public static boolean tickRetreat(MobEntity mob, ServerPlayerEntity owner, long worldTime) {
        State state = STATES.get(mob.getUuid());
        if (state == null && SquadTags.isRetreating(mob)) {
            SquadTags.setRetreating(mob, false);
            mob.setTarget(owner);
            beginRetreat(mob, owner, worldTime);
            state = STATES.get(mob.getUuid());
        }
        if (state == null || !SquadTags.isRetreating(mob)) return false;

        boolean visible = canOwnerSee(owner, mob.getEyePos());
        double distanceToCover = mob.squaredDistanceTo(state.retreatPosition);

        if (visible) {
            state.hiddenSince = -1L;
            if (worldTime - state.lastPathUpdate >= 20L || mob.getNavigation().isIdle()) {
                Vec3d replacementCover = findHiddenPosition(mob, owner);
                if (replacementCover != null) state.retreatPosition = replacementCover;
                mob.getNavigation().startMovingTo(
                        state.retreatPosition.x, state.retreatPosition.y, state.retreatPosition.z, 1.12);
                state.lastPathUpdate = worldTime;
            }
            // Do not erase a retreating mob while the player can still see it.
            return false;
        }

        if (distanceToCover > 3.0 * 3.0 && worldTime - state.retreatStartedAt < MAX_RETREAT_TICKS) {
            if (worldTime - state.lastPathUpdate >= 20L || mob.getNavigation().isIdle()) {
                mob.getNavigation().startMovingTo(
                        state.retreatPosition.x, state.retreatPosition.y, state.retreatPosition.z, 1.12);
                state.lastPathUpdate = worldTime;
            }
            return false;
        }

        mob.getNavigation().stop();
        if (state.hiddenSince < 0L) state.hiddenSince = worldTime;
        return worldTime - state.hiddenSince >= HIDDEN_WAIT_TICKS;
    }

    /** Exposes the current hidden destination to the high-priority retreat Goal. */
    public static Vec3d getRetreatPosition(MobEntity mob) {
        State state = STATES.get(mob.getUuid());
        return state == null ? null : state.retreatPosition;
    }

    /** Finds a nearby safe floor position screened from the owner. */
    private static Vec3d findHiddenPosition(MobEntity mob, ServerPlayerEntity owner) {
        if (!(mob.getWorld() instanceof ServerWorld world)) return null;
        BlockPos origin = mob.getBlockPos();
        Vec3d best = null;
        double bestScore = Double.MAX_VALUE;

        for (int radius : new int[]{4, 6, 8, 10}) {
            for (int i = 0; i < 16; i++) {
                double angle = i * (Math.PI / 8.0);
                int x = origin.getX() + (int) Math.round(Math.cos(angle) * radius);
                int z = origin.getZ() + (int) Math.round(Math.sin(angle) * radius);
                for (int dy = -2; dy <= 3; dy++) {
                    BlockPos feet = new BlockPos(x, origin.getY() + dy, z);
                    if (!world.isChunkLoaded(new ChunkPos(feet).toLong())) continue;
                    if (!world.getBlockState(feet).isAir() || !world.getBlockState(feet.up()).isAir()) continue;
                    if (!world.getFluidState(feet).isEmpty() || !world.getFluidState(feet.up()).isEmpty()) continue;
                    if (!world.getBlockState(feet.down()).isSolidBlock(world, feet.down())) continue;

                    Vec3d candidate = feet.toCenterPos();
                    if (canOwnerSee(owner, candidate.add(0.0, mob.getHeight() * 0.75, 0.0))) continue;
                    double score = mob.squaredDistanceTo(candidate);
                    if (score < bestScore) {
                        bestScore = score;
                        best = candidate;
                    }
                }
            }
        }
        return best;
    }

    private static boolean canOwnerSee(ServerPlayerEntity owner, Vec3d point) {
        HitResult hit = owner.getWorld().raycast(new RaycastContext(
                owner.getEyePos(), point,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                owner
        ));
        return hit.getType() == HitResult.Type.MISS;
    }

    public static void recordContribution(MobEntity mob, long worldTime) {
        State state = STATES.computeIfAbsent(mob.getUuid(),
                ignored -> new State(Double.MAX_VALUE, worldTime));
        state.lastContributionAt = worldTime;
        state.lastProgressAt = worldTime;
        state.idleSince = -1L;
    }

    public static void forget(MobEntity mob) {
        STATES.remove(mob.getUuid());
        SquadTags.setRetreating(mob, false);
    }

    public static void prune(Set<UUID> loadedMemberIds) {
        STATES.keySet().removeIf(uuid -> !loadedMemberIds.contains(uuid));
    }

    private static final class State {
        private double bestDistanceSquared;
        private long lastProgressAt;
        private long lastContributionAt = -1_000_000L;
        private long idleSince = -1L;
        private Vec3d retreatPosition = Vec3d.ZERO;
        private long retreatStartedAt;
        private long lastPathUpdate;
        private long hiddenSince = -1L;

        private State(double bestDistanceSquared, long lastProgressAt) {
            this.bestDistanceSquared = bestDistanceSquared;
            this.lastProgressAt = lastProgressAt;
        }
    }
}
