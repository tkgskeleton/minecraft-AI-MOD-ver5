package dev.relentlesssquad.ai.mixin;

import dev.relentlesssquad.ai.SquadTags;
import dev.relentlesssquad.ai.StuckMobTracker;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityDamageMixin {
    @Inject(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z",
            at = @At("HEAD"), cancellable = true)
    private void rsai$preventSquadFriendlyFire(DamageSource source, float amount,
                                                CallbackInfoReturnable<Boolean> cir) {
        Entity attacker = source.getAttacker() != null ? source.getAttacker() : source.getSource();
        LivingEntity victim = (LivingEntity) (Object) this;
        if (attacker instanceof CreeperEntity creeper && SquadTags.isControlled(creeper)
                && victim instanceof MobEntity) {
            cir.setReturnValue(false);
        }
    }
    @Inject(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At("RETURN"))
    private void rsai$recordSquadContribution(DamageSource source, float amount,
                                               CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue()) return;
        LivingEntity victim = (LivingEntity) (Object) this;
        Entity attacker = source.getAttacker();
        if (victim instanceof ServerPlayerEntity && attacker instanceof MobEntity mob
                && SquadTags.isMember(mob) && !SquadTags.isRetreating(mob)) {
            StuckMobTracker.recordContribution(mob, mob.getWorld().getTime());
        }
    }

}
