package dev.relentlesssquad.ai.mixin;

import dev.relentlesssquad.ai.PlayerPlacedBlockTracker;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
public abstract class BlockItemMixin {
    @Inject(method = "place(Lnet/minecraft/item/ItemPlacementContext;)Lnet/minecraft/util/ActionResult;", at = @At("RETURN"))
    private void rsai$recordPlayerPlacedBlock(ItemPlacementContext context, CallbackInfoReturnable<ActionResult> cir) {
        if (!cir.getReturnValue().isAccepted() || !(context.getWorld() instanceof ServerWorld world)) return;
        if (context.getPlayer() instanceof ServerPlayerEntity) {
            PlayerPlacedBlockTracker.mark(world, context.getBlockPos());
        }
    }
}
