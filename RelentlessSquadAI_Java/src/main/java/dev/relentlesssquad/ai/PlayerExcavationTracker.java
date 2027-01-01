package dev.relentlesssquad.ai;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Short-term evidence of a player digging a narrow shaft, used to recognize capped pits. */
public final class PlayerExcavationTracker {
    private static final long MEMORY_TICKS = 20L * 60L;
    private static final int MAX_TRACKED_BREAKS = 50_000;
    private static final Map<Key, Long> BROKEN = new LinkedHashMap<>();

    private PlayerExcavationTracker() {}

    public static void mark(ServerWorld world, ServerPlayerEntity player, BlockPos pos) {
        Key key = new Key(world, player.getUuid(), pos.toImmutable());
        BROKEN.remove(key);
        BROKEN.put(key, world.getTime());
        prune(world, player.getUuid());
        while (BROKEN.size() > MAX_TRACKED_BREAKS) {
            Iterator<Key> oldest = BROKEN.keySet().iterator();
            if (!oldest.hasNext()) break;
            oldest.next();
            oldest.remove();
        }
    }

    public static boolean isDeepShaft(ServerWorld world, ServerPlayerEntity player) {
        prune(world, player.getUuid());
        int surfaceY = world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                player.getBlockX(), player.getBlockZ());
        if (surfaceY - player.getBlockY() < 2) return false;

        Set<Integer> dugLevels = new HashSet<>();
        for (Key key : BROKEN.keySet()) {
            if (key.world != world || !key.owner.equals(player.getUuid())) continue;
            if (Math.abs(key.pos.getX() - player.getBlockX()) > 1
                    || Math.abs(key.pos.getZ() - player.getBlockZ()) > 1) continue;
            int relativeY = key.pos.getY() - player.getBlockY();
            if (relativeY >= 0 && relativeY <= 5) dugLevels.add(key.pos.getY());
        }
        return dugLevels.size() >= 3;
    }

    public static void prune(ServerWorld world) {
        long now = world.getTime();
        Iterator<Map.Entry<Key, Long>> iterator = BROKEN.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Key, Long> entry = iterator.next();
            if (entry.getKey().world == world && now - entry.getValue() > MEMORY_TICKS) {
                iterator.remove();
            }
        }
    }

    private static void prune(ServerWorld world, UUID owner) {
        long now = world.getTime();
        Iterator<Map.Entry<Key, Long>> iterator = BROKEN.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Key, Long> entry = iterator.next();
            Key key = entry.getKey();
            if (key.world == world && key.owner.equals(owner) && now - entry.getValue() > MEMORY_TICKS) {
                iterator.remove();
            }
        }
    }

    private static final class Key {
        private final ServerWorld world;
        private final UUID owner;
        private final BlockPos pos;

        private Key(ServerWorld world, UUID owner, BlockPos pos) {
            this.world = world;
            this.owner = owner;
            this.pos = pos;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && world == key.world && owner.equals(key.owner) && pos.equals(key.pos);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * System.identityHashCode(world) + owner.hashCode()) + pos.hashCode();
        }
    }
}
