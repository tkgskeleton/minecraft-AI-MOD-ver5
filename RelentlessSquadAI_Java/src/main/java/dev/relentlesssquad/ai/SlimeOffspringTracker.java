package dev.relentlesssquad.ai;

import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/** Tags vanilla split children immediately; they remain distractions but never occupy squad slots. */
public final class SlimeOffspringTracker {
    private static final List<PendingSplit> PENDING = new ArrayList<>();

    private SlimeOffspringTracker() {}

    public static void record(ServerWorld world, UUID owner, BlockPos position) {
        if (owner == null) return;
        PENDING.add(new PendingSplit(world, owner, position.toImmutable(), world.getTime() + 20L));
    }

    public static void process(ServerWorld world) {
        Iterator<PendingSplit> iterator = PENDING.iterator();
        while (iterator.hasNext()) {
            PendingSplit split = iterator.next();
            if (split.world != world) continue;

            Box search = new Box(split.position).expand(4.0);
            List<SlimeEntity> children = world.getEntitiesByClass(
                    SlimeEntity.class,
                    search,
                    slime -> !SquadTags.isMember(slime)
                            && !SquadTags.isOffspring(slime)
                            && slime.age <= 10
                            && slime.squaredDistanceTo(split.position.toCenterPos()) <= 16.0
            );
            for (SlimeEntity child : children) {
                SquadTags.tagOffspring(child, split.owner);
                child.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 600, 0, true, false, true));
                child.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 600, 1, true, false, true));
            }

            if (!children.isEmpty() || world.getTime() >= split.expiresAt) iterator.remove();
        }
    }

    private record PendingSplit(ServerWorld world, UUID owner, BlockPos position, long expiresAt) {}
}
