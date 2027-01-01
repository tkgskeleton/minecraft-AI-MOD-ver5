package dev.relentlesssquad.ai.mixin;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.SpawnHelper;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Prevents the ordinary natural-spawn pipeline from creating hostile MONSTER mobs.
 * Scripted squad spawns use SpawnReason.TRIGGERED and do not pass through this test.
 */
@Mixin(SpawnHelper.Info.class)
public abstract class SpawnHelperInfoMixin {
    @Inject(
            method = "test(Lnet/minecraft/entity/EntityType;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/world/chunk/Chunk;)Z",
            at = @At("HEAD"), cancellable = true
    )
    private void rsai$disableNaturalMonsterSpawns(EntityType<?> type, BlockPos pos, Chunk chunk,
                                                   CallbackInfoReturnable<Boolean> cir) {
        if (type.getSpawnGroup() == SpawnGroup.MONSTER) {
            cir.setReturnValue(false);
        }
    }
}
