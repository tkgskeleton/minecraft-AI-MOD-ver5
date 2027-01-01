package dev.relentlesssquad.ai;

import dev.relentlesssquad.ai.goals.CreeperBreachGoal;
import dev.relentlesssquad.ai.goals.PhantomLowPursuitGoal;
import dev.relentlesssquad.ai.goals.SkeletonCoverGoal;
import dev.relentlesssquad.ai.goals.TacticalRetreatGoal;
import dev.relentlesssquad.ai.goals.SpiderAmbushGoal;
import dev.relentlesssquad.ai.goals.WitchHitAndRunGoal;
import dev.relentlesssquad.ai.goals.WitchSupportGoal;
import dev.relentlesssquad.ai.goals.ZombieEscortGoal;
import dev.relentlesssquad.ai.goals.ZombieFlankGoal;
import dev.relentlesssquad.ai.mixin.MobEntityAccessor;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.mob.ZombieEntity;

/** Preserve vanilla combat goals and add only focused squad-role behaviors. */
public final class SquadAiInstaller {
    private SquadAiInstaller() {}

    public static void install(MobEntity mob) {
        MobEntityAccessor access = (MobEntityAccessor) mob;
        // The director owns target acquisition; vanilla target selectors must not overwrite it.
        access.rsai$getTargetSelector().clear(goal -> true);
        // A retreat must not be interrupted by vanilla attack/navigation Goals after target is cleared.
        access.rsai$getGoalSelector().add(-1, new TacticalRetreatGoal(mob));

        if (mob instanceof DrownedEntity) {
            // Drowned retain their vanilla aquatic navigation and trident/melee behavior.
        } else if (mob instanceof ZombieEntity zombie && zombie.isBaby()) {
            access.rsai$getGoalSelector().add(1, new ZombieFlankGoal(zombie));
        } else if (mob instanceof ZombieEntity zombie) {
            access.rsai$getGoalSelector().add(1, new ZombieEscortGoal(zombie));
        } else if (mob instanceof SpiderEntity spider) {
            access.rsai$getGoalSelector().add(1, new SpiderAmbushGoal(spider));
        } else if (mob instanceof SkeletonEntity skeleton) {
            access.rsai$getGoalSelector().add(1, new SkeletonCoverGoal(skeleton));
        } else if (mob instanceof CreeperEntity creeper) {
            access.rsai$getGoalSelector().add(0, new CreeperBreachGoal(creeper));
        } else if (mob instanceof WitchEntity witch) {
            access.rsai$getGoalSelector().add(0, new WitchHitAndRunGoal(witch));
            access.rsai$getGoalSelector().add(3, new WitchSupportGoal(witch));
        } else if (mob instanceof PhantomEntity phantom) {
            access.rsai$getGoalSelector().add(1, new PhantomLowPursuitGoal(phantom));
        } else if (mob instanceof SlimeEntity) {
            // Vanilla slime jumping remains active; director and offspring tracker add mobility.
        }
    }
}
