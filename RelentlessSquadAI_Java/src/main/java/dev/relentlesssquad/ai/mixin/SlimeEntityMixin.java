package dev.relentlesssquad.ai.mixin;

import dev.relentlesssquad.ai.SlimeOffspringTracker;
import dev.relentlesssquad.ai.SquadTags;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Mixin(SlimeEntity.class)
public abstract class SlimeEntityMixin {
    @Inject(method = "remove(Lnet/minecraft/entity/Entity$RemovalReason;)V", at = @At("HEAD"))
    private void rsai$rememberSquadSplit(Entity.RemovalReason reason, CallbackInfo ci) {
        SlimeEntity slime = (SlimeEntity) (Object) this;
        if (reason != Entity.RemovalReason.KILLED || !SquadTags.isMember(slime) || slime.getSize() <= 1) {
            return;
        }
        if (slime.getWorld() instanceof ServerWorld world) {
            UUID owner = SquadTags.owner(slime);
            SlimeOffspringTracker.record(world, owner, slime.getBlockPos());
        }
    }

    @Inject(method = "getDamageAmount()F", at = @At("RETURN"), cancellable = true)
    private void rsai$increaseSlimeDamage(CallbackInfoReturnable<Float> cir) {
        SlimeEntity slime = (SlimeEntity) (Object) this;
        if (SquadTags.isControlled(slime)) {
            cir.setReturnValue(cir.getReturnValue() + 2.0F);
        }
    }
}
