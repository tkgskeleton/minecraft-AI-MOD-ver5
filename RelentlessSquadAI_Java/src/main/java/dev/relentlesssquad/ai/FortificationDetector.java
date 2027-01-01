package dev.relentlesssquad.ai;

import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Detects a repeatedly occupied, substantially enclosed player-built position. */
public final class FortificationDetector {
    private static final int REQUIRED_STATIONARY_SAMPLES = 6;
    private static final long FORTIFICATION_MEMORY_TICKS = 1_800L;
    private static final Map<UUID, MotionSample> MOTION = new HashMap<>();

    private FortificationDetector() {}

    public static void forget(UUID playerId) {
        MOTION.remove(playerId);
    }

    /** Called once per second by SquadDirector. */
    public static boolean isFortified(ServerPlayerEntity player) {
        long now = player.getWorld().getTime();
        MotionSample sample = MOTION.computeIfAbsent(player.getUuid(), ignored -> new MotionSample(player.getPos()));

        if (sample.lastPos.squaredDistanceTo(player.getPos()) <= 0.8) {
            sample.stationarySamples = Math.min(sample.stationarySamples + 1, REQUIRED_STATIONARY_SAMPLES + 2);
        } else {
            sample.stationarySamples = 0;
        }
        sample.lastPos = player.getPos();

        // The classic three-block shaft with a player-placed cap is an immediate, high-confidence trigger.
        // Other bases still require the stationary sampling window to avoid reacting to a passing wall.
        if (hasPlayerPlacedRoof(player)
                || sample.stationarySamples >= REQUIRED_STATIONARY_SAMPLES && hasBuiltEnclosure(player)) {
            sample.fortifiedUntil = now + FORTIFICATION_MEMORY_TICKS;
        }
        return now < sample.fortifiedUntil;
    }

    private static boolean hasPlayerPlacedRoof(ServerPlayerEntity player) {
        if (!(player.getWorld() instanceof net.minecraft.server.world.ServerWorld world)
                || !PlayerExcavationTracker.isDeepShaft(world, player)) return false;
        Vec3d start = player.getEyePos();
        Vec3d end = start.add(0.0, 5.0, 0.0);
        BlockHitResult hit = world.raycast(new RaycastContext(
                start, end,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                player
        ));
        return hit.getType() == HitResult.Type.BLOCK
                && PlayerPlacedBlockTracker.isRecentPlayerPlaced(world, hit.getBlockPos());
    }

    private static boolean hasBuiltEnclosure(ServerPlayerEntity player) {
        int builtDirections = 0;
        boolean[] quadrants = new boolean[4];
        Vec3d base = player.getPos().add(0.0, 1.0, 0.0);
        for (int i = 0; i < 16; i++) {
            double angle = (Math.PI * 2.0 * i) / 16.0;
            Vec3d end = base.add(Math.cos(angle) * 8.0, 0.0, Math.sin(angle) * 8.0);
            BlockHitResult hit = player.getWorld().raycast(new RaycastContext(
                    base, end,
                    RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE,
                    player
            ));
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            String path = Registries.BLOCK.getId(player.getWorld().getBlockState(hit.getBlockPos()).getBlock()).getPath();
            if (player.getWorld() instanceof net.minecraft.server.world.ServerWorld world
                    && (PlayerPlacedBlockTracker.isRecentPlayerPlaced(world, hit.getBlockPos()) || looksConstructed(path))) {
                builtDirections++;
                quadrants[i / 4] = true;
            }
        }
        int coveredQuadrants = 0;
        for (boolean covered : quadrants) if (covered) coveredQuadrants++;
        return builtDirections >= 5 && coveredQuadrants >= 3;
    }

    public static boolean looksConstructed(String path) {
        return path.contains("_planks")
                || path.contains("stone_brick")
                || path.contains("bricks")
                || path.contains("glass")
                || path.contains("concrete")
                || path.contains("terracotta")
                || path.contains("wool")
                || path.contains("_door")
                || path.contains("_fence")
                || path.contains("_wall")
                || path.contains("_stairs")
                || path.contains("_slab")
                || path.contains("trapdoor");
    }

    private static final class MotionSample {
        private Vec3d lastPos;
        private int stationarySamples;
        private long fortifiedUntil = -1L;

        private MotionSample(Vec3d initialPos) {
            this.lastPos = initialPos;
        }
    }
}
