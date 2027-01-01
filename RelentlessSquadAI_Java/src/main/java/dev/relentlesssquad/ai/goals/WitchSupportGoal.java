package dev.relentlesssquad.ai.goals;

import dev.relentlesssquad.ai.SquadTags;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.util.math.Box;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

/** Periodically chooses suitable nearby allies and refreshes a short tactical buff. */
public final class WitchSupportGoal extends Goal {
    private final WitchEntity witch;
    private long nextSupportAt;

    public WitchSupportGoal(WitchEntity witch) {
        this.witch = witch;
        setControls(EnumSet.noneOf(Control.class));
    }

    @Override
    public boolean canStart() {
        return witch.isAlive() && witch.getWorld().getTime() >= nextSupportAt
                && hasBuffableAlly();
    }

    @Override
    public boolean shouldContinue() {
        return false;
    }

    @Override
    public void start() {
        nextSupportAt = witch.getWorld().getTime() + 200L;
        Box area = witch.getBoundingBox().expand(11.0);
        List<MobEntity> allies = witch.getWorld().getEntitiesByClass(
                MobEntity.class, area,
                ally -> ally != witch && ally.isAlive() && SquadTags.sameSquad(witch, ally)
        );
        allies.sort(Comparator.comparingInt(this::supportPriority)
                .thenComparingDouble(witch::squaredDistanceTo));

        int affected = 0;
        for (MobEntity ally : allies) {
            if (affected >= 3) break;
            if (ally instanceof ZombieEntity || ally instanceof DrownedEntity
                    || ally instanceof SpiderEntity || ally instanceof SlimeEntity) {
                refresh(ally, StatusEffects.STRENGTH, 220);
                refresh(ally, StatusEffects.SPEED, 220);
                affected++;
            } else {
                refresh(ally, StatusEffects.RESISTANCE, 180);
                affected++;
            }
        }
        // The witch keeps a defensive reserve rather than being the first unit to collapse.
        refresh(witch, StatusEffects.RESISTANCE, 160);
    }

    private int supportPriority(MobEntity ally) {
        return ally instanceof ZombieEntity || ally instanceof DrownedEntity
                || ally instanceof SpiderEntity || ally instanceof SlimeEntity ? 0 : 1;
    }

    private boolean hasBuffableAlly() {
        return !witch.getWorld().getEntitiesByClass(
                MobEntity.class, witch.getBoundingBox().expand(11.0),
                ally -> ally != witch && ally.isAlive() && SquadTags.sameSquad(witch, ally)
        ).isEmpty();
    }

    private void refresh(MobEntity mob, net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.effect.StatusEffect> effect,
                         int duration) {
        var current = mob.getStatusEffect(effect);
        if (current == null || current.getDuration() < 60) {
            mob.addStatusEffect(new StatusEffectInstance(effect, duration, 0, true, false, true));
        }
    }
}
