package dev.relentlesssquad;

import dev.relentlesssquad.ai.SlimeOffspringTracker;
import dev.relentlesssquad.ai.SquadDirector;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.world.ServerWorld;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class RelentlessSquadAI implements ModInitializer {
    public static final String MOD_ID = "relentless_squad_ai";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerWorld serverWorld && player instanceof net.minecraft.server.network.ServerPlayerEntity serverPlayer) {
                dev.relentlesssquad.ai.PlayerPlacedBlockTracker.unmark(serverWorld, pos);
                dev.relentlesssquad.ai.PlayerExcavationTracker.mark(serverWorld, serverPlayer, pos);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            SquadDirector.tickServer(server);
            for (var world : server.getWorlds()) SlimeOffspringTracker.process(world);
        });
        LOGGER.info("Relentless Squad AI initialized for Minecraft 1.21.1.");
    }
}
