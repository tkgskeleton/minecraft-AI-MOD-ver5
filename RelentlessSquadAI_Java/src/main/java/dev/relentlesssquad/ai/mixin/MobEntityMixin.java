package dev.relentlesssquad.ai.mixin;

import dev.relentlesssquad.ai.SquadAiInstaller;
import dev.relentlesssquad.ai.SquadTags;
import dev.relentlesssquad.ai.TacticalSpeed;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(MobEntity.class)
public abstract class MobEntityMixin {
    @Unique
    private boolean rsai$goalsInstalled;

    @Inject(method = "tick", at = @At("HEAD"))
    private void rsai$lockSquadTarget(CallbackInfo ci) {
        MobEntity mob = (MobEntity) (Object) this;
        if (!SquadTags.isControlled(mob) || !(mob.getWorld() instanceof ServerWorld world)) return;

        if (!rsai$goalsInstalled) {
            SquadAiInstaller.install(mob);
            rsai$goalsInstalled = true;
        }
        if (mob instanceof DrownedEntity drowned) {
            if (drowned.isTouchingWater() || drowned.isSubmergedInWater()) {
                TacticalSpeed.apply(drowned, TacticalSpeed.DROWNED_SWIM, 0.12);
            } else {
                TacticalSpeed.remove(drowned, TacticalSpeed.DROWNED_SWIM);
            }
        }
        // Install the retreat override even when a persisted retreat tag survives a chunk unload.
        if (SquadTags.isRetreating(mob)) return;

        UUID ownerId = SquadTags.owner(mob);
        ServerPlayerEntity owner = ownerId == null ? null
                : world.getServer().getPlayerManager().getPlayer(ownerId);
        if (owner != null && owner.getServerWorld() == world && owner.isAlive()
                && !owner.isSpectator() && !owner.isCreative()) {
            // The live player entity is the squad's shared, line-of-sight-independent target anchor.
            if (mob.getTarget() != owner) mob.setTarget(owner);
            if (mob instanceof EndermanEntity enderman) {
                if (!ownerId.equals(enderman.getAngryAt()) || enderman.getAngerTime() < 1_000) {
                    enderman.setAngryAt(ownerId);
                    enderman.setAngerTime(1_000_000);
                }
                if (!enderman.isProvoked()) enderman.setProvoked();
            }
        } else if (mob.getTarget() != null) {
            mob.setTarget(null);
        }
    }

    @Inject(method = "checkDespawn", at = @At("HEAD"), cancellable = true)
    private void rsai$keepSquadMember(CallbackInfo ci) {
        if (SquadTags.isMember((MobEntity) (Object) this)) ci.cancel();
    }
}
