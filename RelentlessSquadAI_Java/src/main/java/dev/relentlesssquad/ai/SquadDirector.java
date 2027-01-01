package dev.relentlesssquad.ai;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Four generic squad slots. Each slot may select any suitable archetype; none is an elite-only slot. */
public final class SquadDirector {
    private static final int SQUAD_SIZE = 4;
    private static final long REPLACEMENT_DELAY = 60L;
    private static final long MAX_SEPARATION_SQUARED = 96L * 96L;
    private static final long ELITE_COOLDOWN_TICKS = 5L * 60L * 20L;
    private static final long WATER_TRIGGER_TICKS = 3L * 20L;
    private static final long ROSTER_REVIEW_TICKS = 30L * 20L;

    private static final Map<SlotKey, Long> SPAWN_DUE = new HashMap<>();
    private static final Map<SlotKey, MobSpec> DESIRED_SPECS = new HashMap<>();
    private static final Set<SlotKey> EVER_SPAWNED = new HashSet<>();
    private static final Set<SlotKey> PRESERVE_SPEC = new HashSet<>();
    private static final Map<UUID, Long> ELITE_NEXT_AT = new HashMap<>();
    private static final Map<UUID, Long> WATER_TICKS = new HashMap<>();
    private static final Map<UUID, Long> NEXT_ROSTER_REVIEW = new HashMap<>();
    private static long serverTicks;

    private SquadDirector() {}

    public static void tickServer(MinecraftServer server) {
        if (++serverTicks % 20L != 0L) return;

        for (ServerWorld world : server.getWorlds()) {
            PlayerPlacedBlockTracker.prune(world);
            PlayerExcavationTracker.prune(world);
        }

        Map<UUID, ServerPlayerEntity> onlinePlayers = new HashMap<>();
        for (ServerWorld world : server.getWorlds()) {
            for (ServerPlayerEntity player : world.getPlayers()) onlinePlayers.put(player.getUuid(), player);
        }

        SPAWN_DUE.keySet().removeIf(key -> !onlinePlayers.containsKey(key.owner()));
        DESIRED_SPECS.keySet().removeIf(key -> !onlinePlayers.containsKey(key.owner()));
        EVER_SPAWNED.removeIf(key -> !onlinePlayers.containsKey(key.owner()));
        PRESERVE_SPEC.removeIf(key -> !onlinePlayers.containsKey(key.owner()));
        ELITE_NEXT_AT.keySet().removeIf(owner -> !onlinePlayers.containsKey(owner));
        WATER_TICKS.keySet().removeIf(owner -> !onlinePlayers.containsKey(owner));
        NEXT_ROSTER_REVIEW.keySet().removeIf(owner -> !onlinePlayers.containsKey(owner));

        Map<UUID, Map<Integer, MobEntity>> loadedMembers = new HashMap<>();
        Set<UUID> loadedMemberIds = new HashSet<>();
        for (ServerWorld world : server.getWorlds()) {
            for (Entity entity : world.iterateEntities()) {
                if (!(entity instanceof MobEntity mob) || !SquadTags.isMember(mob)) continue;
                loadedMemberIds.add(mob.getUuid());

                UUID owner = SquadTags.owner(mob);
                ServerPlayerEntity player = owner == null ? null : onlinePlayers.get(owner);
                if (player == null || player.getServerWorld() != world) {
                    StuckMobTracker.forget(mob);
                    mob.discard();
                    continue;
                }

                int slot = SquadTags.slot(mob);
                if (slot < 0 || slot >= SQUAD_SIZE) {
                    StuckMobTracker.forget(mob);
                    mob.discard();
                    continue;
                }

                Map<Integer, MobEntity> slots = loadedMembers.computeIfAbsent(owner, ignored -> new HashMap<>());
                MobEntity previous = slots.putIfAbsent(slot, mob);
                if (previous != null) {
                    StuckMobTracker.forget(mob);
                    mob.discard();
                }
            }
        }

        StuckMobTracker.prune(loadedMemberIds);
        for (ServerPlayerEntity player : onlinePlayers.values()) {
            maintainPlayer(player, loadedMembers.computeIfAbsent(player.getUuid(), ignored -> new HashMap<>()));
        }
    }

    private static void maintainPlayer(ServerPlayerEntity player, Map<Integer, MobEntity> members) {
        UUID owner = player.getUuid();
        ServerWorld world = player.getServerWorld();

        if (!player.isAlive() || player.isSpectator() || player.isCreative()
                || world.getDifficulty() == Difficulty.PEACEFUL) {
            discardMembers(members);
            FortificationDetector.forget(owner);
            WATER_TICKS.remove(owner);
            NEXT_ROSTER_REVIEW.remove(owner);
            return;
        }

        boolean fortified = FortificationDetector.isFortified(player)
                && world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
        boolean underwaterLong = updateWaterTime(player);
        requestContextualMember(owner, members, EntityType.CREEPER, fortified, fortified, underwaterLong);
        requestContextualMember(owner, members, EntityType.DROWNED, underwaterLong, fortified, underwaterLong);
        cancelExpiredContextualSpawn(owner, members, player, world, fortified, underwaterLong);

        long now = world.getTime();
        reviewOneRosterSlot(player, members, fortified, underwaterLong, now);
        for (int slot = 0; slot < SQUAD_SIZE; slot++) {
            SlotKey key = new SlotKey(owner, slot);
            MobEntity current = members.get(slot);
            MobSpec desired = DESIRED_SPECS.computeIfAbsent(key,
                    ignored -> chooseDynamicSpec(world, player));

            if (current != null && current.squaredDistanceTo(player) > MAX_SEPARATION_SQUARED
                    && !SquadTags.isRetreating(current)) {
                if (!StuckMobTracker.beginRetreat(current, player, now)) {
                    // At extreme separation a nearby hidden spawn point may be unavailable; retry next pass.
                    continue;
                }
            }

            if (current != null && SquadTags.isRetreating(current)) {
                if (StuckMobTracker.tickRetreat(current, player, now)) {
                    MobSpec replacementSpec;
                    if (PRESERVE_SPEC.contains(key)) {
                        replacementSpec = DESIRED_SPECS.getOrDefault(key, specFromMob(current));
                    } else if (isElite(current)) {
                        // An elite may reposition, but may not be downgraded to an ordinary mob.
                        replacementSpec = specFromMob(current);
                    } else {
                        replacementSpec = chooseDynamicSpec(world, player);
                    }
                    StuckMobTracker.forget(current);
                    current.discard();
                    members.remove(slot);
                    DESIRED_SPECS.put(key, replacementSpec);
                    PRESERVE_SPEC.add(key);
                    SPAWN_DUE.put(key, now + REPLACEMENT_DELAY);
                    // Keep the selected replacement through the respawn delay; it is cleared only after spawn.
                }
                continue;
            }

            if (current != null && !matches(current, desired)) {
                // Type changes are also real tactical retreats, never visible instant swaps.
                PRESERVE_SPEC.add(key);
                if (StuckMobTracker.beginRetreat(current, player, now)) continue;
                maintainIndividual(current, player);
                continue;
            }

            if (current == null) {
                if (!SPAWN_DUE.containsKey(key)) {
                    long firstDelay = EVER_SPAWNED.contains(key) ? REPLACEMENT_DELAY : slot * 25L;
                    SPAWN_DUE.put(key, now + firstDelay);
                    if (EVER_SPAWNED.contains(key) && !PRESERVE_SPEC.contains(key)) {
                        // Contextual roles persist while the triggering situation remains active.
                        boolean keepCreeper = desired.type() == EntityType.CREEPER && fortified;
                        boolean keepDrowned = desired.type() == EntityType.DROWNED && underwaterLong;
                        if (!keepCreeper && !keepDrowned) {
                            // A death is a new weighted selection. Elite preservation is reserved for tactical retreats.
                            desired = chooseDynamicSpec(world, player);
                            DESIRED_SPECS.put(key, desired);
                        }
                    }
                }
                long due = SPAWN_DUE.getOrDefault(key, now + REPLACEMENT_DELAY);
                if (now >= due) {
                    MobEntity spawned = spawnMember(world, player, owner, slot, desired);
                    if (spawned != null) {
                        members.put(slot, spawned);
                        SPAWN_DUE.remove(key);
                        EVER_SPAWNED.add(key);
                        PRESERVE_SPEC.remove(key);
                    }
                }
            } else {
                if (StuckMobTracker.shouldBeginRetreat(current, player, now)
                        && StuckMobTracker.beginRetreat(current, player, now)) {
                    continue;
                }
                maintainIndividual(current, player);
                SPAWN_DUE.remove(key);
                EVER_SPAWNED.add(key);
            }
        }
    }


    /** Periodically rotates one ordinary slot so the composition reacts to the player's current situation. */
    private static void reviewOneRosterSlot(ServerPlayerEntity player, Map<Integer, MobEntity> members,
                                            boolean fortified, boolean underwater, long now) {
        UUID owner = player.getUuid();
        long nextReview = NEXT_ROSTER_REVIEW.computeIfAbsent(owner,
                ignored -> now + ROSTER_REVIEW_TICKS);
        if (now < nextReview) return;
        NEXT_ROSTER_REVIEW.put(owner, now + ROSTER_REVIEW_TICKS);

        List<Integer> eligible = new ArrayList<>();
        for (int slot = 0; slot < SQUAD_SIZE; slot++) {
            MobEntity mob = members.get(slot);
            SlotKey key = new SlotKey(owner, slot);
            if (mob == null || !mob.isAlive() || SquadTags.isRetreating(mob)
                    || isElite(mob) || PRESERVE_SPEC.contains(key)) continue;
            if (mob instanceof CreeperEntity && fortified) continue;
            if (mob instanceof DrownedEntity && underwater) continue;
            eligible.add(slot);
        }
        if (eligible.isEmpty()) return;

        int slot = eligible.get(player.getRandom().nextInt(eligible.size()));
        MobEntity current = members.get(slot);
        MobSpec next = chooseDynamicSpec(player.getServerWorld(), player);
        if (matches(current, next)) return;

        SlotKey key = new SlotKey(owner, slot);
        DESIRED_SPECS.put(key, next);
        PRESERVE_SPEC.add(key);
    }

    private static boolean updateWaterTime(ServerPlayerEntity player) {
        UUID owner = player.getUuid();
        long ticks = WATER_TICKS.getOrDefault(owner, 0L);
        if (player.isSubmergedInWater() || player.isTouchingWater()) {
            ticks = Math.min(ticks + 20L, 20L * 60L);
        } else {
            ticks = Math.max(0L, ticks - 40L);
        }
        WATER_TICKS.put(owner, ticks);
        return ticks >= WATER_TRIGGER_TICKS;
    }

    /** Do not spawn a contextual creeper/drowned after the situation that requested it has ended. */
    private static void cancelExpiredContextualSpawn(UUID owner, Map<Integer, MobEntity> members,
                                                     ServerPlayerEntity player, ServerWorld world,
                                                     boolean fortified, boolean underwater) {
        for (int slot = 0; slot < SQUAD_SIZE; slot++) {
            if (members.get(slot) != null) continue;
            SlotKey key = new SlotKey(owner, slot);
            if (!PRESERVE_SPEC.contains(key)) continue;
            MobSpec desired = DESIRED_SPECS.get(key);
            if (desired == null) continue;
            boolean expiredCreeper = desired.type() == EntityType.CREEPER && !fortified;
            boolean expiredDrowned = desired.type() == EntityType.DROWNED && !underwater;
            if (expiredCreeper || expiredDrowned) {
                DESIRED_SPECS.put(key, chooseDynamicSpec(world, player));
                PRESERVE_SPEC.remove(key);
            }
        }
    }

    /** Replace one ordinary member when the player's current environment calls for a counter-role. */
    private static void requestContextualMember(UUID owner, Map<Integer, MobEntity> members,
                                                EntityType<?> requested, boolean condition,
                                                boolean fortified, boolean underwater) {
        if (!condition || hasType(owner, members, requested)) return;
        for (int slot = 0; slot < SQUAD_SIZE; slot++) {
            SlotKey key = new SlotKey(owner, slot);
            MobEntity current = members.get(slot);
            MobSpec assigned = DESIRED_SPECS.get(key);
            if (current != null && isElite(current)) continue;
            if (assigned != null && isEliteSpec(assigned)) continue;
            if (assigned != null && assigned.type() == EntityType.CREEPER
                    && requested != EntityType.CREEPER && fortified) continue;
            if (assigned != null && assigned.type() == EntityType.DROWNED
                    && requested != EntityType.DROWNED && underwater) continue;
            if (current instanceof CreeperEntity && requested != EntityType.CREEPER && fortified) continue;
            if (current instanceof DrownedEntity && requested != EntityType.DROWNED && underwater) continue;

            DESIRED_SPECS.put(key, new MobSpec(requested, false));
            PRESERVE_SPEC.add(key);
            return;
        }
    }

    private static boolean hasType(UUID owner, Map<Integer, MobEntity> members, EntityType<?> type) {
        for (MobEntity mob : members.values()) if (mob.getType() == type) return true;
        for (Map.Entry<SlotKey, MobSpec> entry : DESIRED_SPECS.entrySet()) {
            if (entry.getKey().owner().equals(owner) && entry.getValue().type() == type) return true;
        }
        return false;
    }

    private static void discardMembers(Map<Integer, MobEntity> members) {
        for (MobEntity mob : members.values()) {
            StuckMobTracker.forget(mob);
            mob.discard();
        }
        members.clear();
    }

    private static void maintainIndividual(MobEntity mob, ServerPlayerEntity player) {
        if (!SquadTags.isRetreating(mob) && mob.getTarget() != player) mob.setTarget(player);

        if (mob instanceof DrownedEntity drowned) {
            if (drowned.isTouchingWater() || drowned.isSubmergedInWater()) {
                TacticalSpeed.apply(drowned, TacticalSpeed.DROWNED_SWIM, 0.12);
            } else {
                TacticalSpeed.remove(drowned, TacticalSpeed.DROWNED_SWIM);
            }
        }

        if (mob instanceof SlimeEntity slime) {
            StatusEffectInstance jump = slime.getStatusEffect(StatusEffects.JUMP_BOOST);
            if (jump == null || jump.getDuration() < 25) {
                slime.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 60, 1, true, false, true));
            }
        }
    }

    private static MobSpec chooseDynamicSpec(ServerWorld world, ServerPlayerEntity player) {
        List<WeightedSpec> pool = new ArrayList<>();
        pool.add(new WeightedSpec(new MobSpec(EntityType.ZOMBIE, false), 22));
        pool.add(new WeightedSpec(new MobSpec(EntityType.SKELETON, false), 21));
        pool.add(new WeightedSpec(new MobSpec(EntityType.SPIDER, false), 18));
        pool.add(new WeightedSpec(new MobSpec(EntityType.ZOMBIE, true), 9));
        long now = serverTicks;
        if (now >= ELITE_NEXT_AT.getOrDefault(player.getUuid(), Long.MIN_VALUE)) {
            pool.add(new WeightedSpec(new MobSpec(EntityType.WITCH, false), 5));
            pool.add(new WeightedSpec(new MobSpec(EntityType.SLIME, false), 4));
            pool.add(new WeightedSpec(new MobSpec(EntityType.ENDERMAN, false), 4));
            if (isNight(world)) pool.add(new WeightedSpec(new MobSpec(EntityType.PHANTOM, false), 4));
        }

        int total = pool.stream().mapToInt(WeightedSpec::weight).sum();
        int roll = player.getRandom().nextInt(total);
        for (WeightedSpec candidate : pool) {
            roll -= candidate.weight();
            if (roll < 0) {
                MobSpec chosen = candidate.spec();
                if (isEliteSpec(chosen)) ELITE_NEXT_AT.put(player.getUuid(), now + ELITE_COOLDOWN_TICKS);
                return chosen;
            }
        }
        return new MobSpec(EntityType.ZOMBIE, false);
    }

    private static MobSpec specFromMob(MobEntity mob) {
        boolean baby = mob instanceof ZombieEntity zombie && !(mob instanceof DrownedEntity) && zombie.isBaby();
        return new MobSpec(mob.getType(), baby);
    }

    private static boolean isElite(MobEntity mob) {
        return mob instanceof WitchEntity || mob instanceof SlimeEntity
                || mob instanceof EndermanEntity || mob instanceof PhantomEntity;
    }

    private static boolean isEliteSpec(MobSpec spec) {
        return spec.type() == EntityType.WITCH || spec.type() == EntityType.SLIME
                || spec.type() == EntityType.ENDERMAN || spec.type() == EntityType.PHANTOM;
    }

    private static boolean matches(MobEntity mob, MobSpec spec) {
        if (mob.getType() != spec.type()) return false;
        if (mob instanceof ZombieEntity zombie && !(mob instanceof DrownedEntity)) return zombie.isBaby() == spec.baby();
        if (mob instanceof SlimeEntity slime) return slime.getSize() == 4;
        return true;
    }

    private static MobEntity spawnMember(ServerWorld world, ServerPlayerEntity player, UUID owner,
                                         int slot, MobSpec spec) {
        BlockPos spawnPos = findSpawnPosition(world, player, slot, spec.type());
        if (spawnPos == null) return null;

        MobEntity mob;
        if (spec.type() == EntityType.ZOMBIE) {
            ZombieEntity zombie = EntityType.ZOMBIE.spawn(world, spawnPos, SpawnReason.TRIGGERED);
            if (zombie == null) return null;
            zombie.setBaby(spec.baby());
            mob = zombie;
        } else if (spec.type() == EntityType.SKELETON) {
            mob = EntityType.SKELETON.spawn(world, spawnPos, SpawnReason.TRIGGERED);
        } else if (spec.type() == EntityType.CREEPER) {
            mob = EntityType.CREEPER.spawn(world, spawnPos, SpawnReason.TRIGGERED);
        } else if (spec.type() == EntityType.SPIDER) {
            mob = EntityType.SPIDER.spawn(world, spawnPos, SpawnReason.TRIGGERED);
        } else if (spec.type() == EntityType.SLIME) {
            SlimeEntity slime = EntityType.SLIME.spawn(world, spawnPos, SpawnReason.TRIGGERED);
            if (slime == null) return null;
            slime.setSize(4, true);
            mob = slime;
        } else if (spec.type() == EntityType.ENDERMAN) {
            mob = EntityType.ENDERMAN.spawn(world, spawnPos, SpawnReason.TRIGGERED);
        } else if (spec.type() == EntityType.PHANTOM) {
            mob = EntityType.PHANTOM.spawn(world, spawnPos, SpawnReason.TRIGGERED);
        } else if (spec.type() == EntityType.DROWNED) {
            mob = EntityType.DROWNED.spawn(world, spawnPos, SpawnReason.TRIGGERED);
        } else if (spec.type() == EntityType.WITCH) {
            mob = EntityType.WITCH.spawn(world, spawnPos, SpawnReason.TRIGGERED);
        } else {
            return null;
        }

        if (mob == null) return null;
        SquadTags.tag(mob, owner, slot);
        mob.setTarget(player);

        if (mob instanceof ZombieEntity zombie && !(mob instanceof DrownedEntity)) {
            mob.equipStack(EquipmentSlot.MAINHAND,
                    zombie.isBaby() ? ItemStack.EMPTY : new ItemStack(Items.WOODEN_SWORD));
            mob.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0.0F);
        }
        if (mob instanceof ZombieEntity zombie && !(mob instanceof DrownedEntity)
                || mob instanceof SkeletonEntity) {
            mob.equipStack(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            mob.setEquipmentDropChance(EquipmentSlot.HEAD, 0.0F);
        }
        if (mob instanceof EndermanEntity enderman) {
            enderman.setAngryAt(owner);
            enderman.setAngerTime(1_000_000);
            enderman.setProvoked();
        }
        if (mob instanceof SlimeEntity slime) {
            slime.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 1_200, 1, true, false, true));
        }
        if (isElite(mob)) ELITE_NEXT_AT.put(owner, serverTicks + ELITE_COOLDOWN_TICKS);
        return mob;
    }

    private static BlockPos findSpawnPosition(ServerWorld world, ServerPlayerEntity player,
                                              int slot, EntityType<?> type) {
        int start = (int) ((player.getUuid().getLeastSignificantBits() + world.getTime() / 20L + slot * 5L) & 15L);
        boolean aquatic = type == EntityType.DROWNED;

        for (int attempt = 0; attempt < 96; attempt++) {
            int direction = (start + attempt) & 15;
            double angle = direction * (Math.PI / 8.0);
            int distance = 14 + (attempt % 11);
            int x = player.getBlockX() + (int) Math.round(Math.cos(angle) * distance);
            int z = player.getBlockZ() + (int) Math.round(Math.sin(angle) * distance);

            if (aquatic) {
                for (int dy = -5; dy <= 5; dy++) {
                    BlockPos feet = new BlockPos(x, player.getBlockY() + dy, z);
                    if (!world.isChunkLoaded(new ChunkPos(feet).toLong())) continue;
                    if (!world.getFluidState(feet).isIn(net.minecraft.registry.tag.FluidTags.WATER)
                            || !world.getFluidState(feet.up()).isIn(net.minecraft.registry.tag.FluidTags.WATER)) continue;
                    if (isUnseenSpawn(world, player, feet)) return feet;
                }
                continue;
            }

            int baseY;
            if (type == EntityType.CREEPER) {
                baseY = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
            } else {
                baseY = player.getBlockY();
            }
            for (int offset = 2; offset >= -3; offset--) {
                BlockPos feet = new BlockPos(x, baseY + offset, z);
                if (!world.isChunkLoaded(new ChunkPos(feet).toLong())) continue;
                if (!world.getBlockState(feet).isAir() || !world.getBlockState(feet.up()).isAir()) continue;
                if (!world.getFluidState(feet).isEmpty() || !world.getFluidState(feet.up()).isEmpty()) continue;
                if (!world.getBlockState(feet.down()).isSolidBlock(world, feet.down())) continue;
                if (feet.getSquaredDistance(player.getBlockPos()) < 14.0 * 14.0) continue;
                if (isUnseenSpawn(world, player, feet)) return feet;
            }
        }
        return null;
    }

    private static boolean isUnseenSpawn(ServerWorld world, ServerPlayerEntity player, BlockPos feet) {
        Vec3d target = feet.toCenterPos().add(0.0, 0.5, 0.0);
        boolean blocked = world.raycast(new RaycastContext(
                player.getEyePos(), target,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                player
        )).getType() != net.minecraft.util.hit.HitResult.Type.MISS;
        if (blocked) return true;

        // An aquatic unit may enter from behind the player's facing direction when water itself is unobstructed.
        Vec3d toSpawn = target.subtract(player.getEyePos()).normalize();
        return toSpawn.dotProduct(player.getRotationVec(1.0F)) < -0.15;
    }

    private static boolean isNight(ServerWorld world) {
        long time = world.getTimeOfDay() % 24_000L;
        return time >= 13_000L && time < 23_000L;
    }

    private record SlotKey(UUID owner, int slot) {}
    private record MobSpec(EntityType<?> type, boolean baby) {}
    private record WeightedSpec(MobSpec spec, int weight) {}
}
