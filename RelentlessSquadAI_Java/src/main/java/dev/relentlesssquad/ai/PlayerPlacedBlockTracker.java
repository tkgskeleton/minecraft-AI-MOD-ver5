package dev.relentlesssquad.ai;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.Map;

/** Short-lived server-side evidence that a block was deliberately placed by a player. */
public final class PlayerPlacedBlockTracker {
    private static final long MEMORY_TICKS = 7L * 24_000L;
    private static final int MAX_TRACKED_BLOCKS = 100_000;
    private static final Map<Key, Long> PLACED = new LinkedHashMap<>();

    private PlayerPlacedBlockTracker() {}

    public static void mark(ServerWorld world, BlockPos pos) {
        Key key = new Key(world, pos.toImmutable());
        PLACED.remove(key);
        PLACED.put(key, world.getTime());
        while (PLACED.size() > MAX_TRACKED_BLOCKS) {
            Iterator<Key> oldest = PLACED.keySet().iterator();
            if (!oldest.hasNext()) break;
            oldest.next();
            oldest.remove();
        }
    }

    public static void unmark(ServerWorld world, BlockPos pos) {
        PLACED.remove(new Key(world, pos.toImmutable()));
    }

    public static boolean isRecentPlayerPlaced(ServerWorld world, BlockPos pos) {
        Long time = PLACED.get(new Key(world, pos.toImmutable()));
        return time != null && world.getTime() - time <= MEMORY_TICKS;
    }

    public static void prune(ServerWorld world) {
        long now = world.getTime();
        Iterator<Map.Entry<Key, Long>> iterator = PLACED.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Key, Long> entry = iterator.next();
            if (entry.getKey().world == world && now - entry.getValue() > MEMORY_TICKS) {
                iterator.remove();
            }
        }
    }

    private static final class Key {
        private final ServerWorld world;
        private final BlockPos pos;

        private Key(ServerWorld world, BlockPos pos) {
            this.world = world;
            this.pos = pos;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && world == key.world && pos.equals(key.pos);
        }

        @Override
        public int hashCode() {
            return 31 * System.identityHashCode(world) + pos.hashCode();
        }
    }
}
