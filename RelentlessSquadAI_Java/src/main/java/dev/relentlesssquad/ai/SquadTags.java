package dev.relentlesssquad.ai;

import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;

import java.util.UUID;

public final class SquadTags {
    public static final String MEMBER = "rsai.member";
    public static final String OFFSPRING = "rsai.offspring";
    public static final String RETREATING = "rsai.retreating";
    private static final String OWNER_PREFIX = "rsai.owner.";
    private static final String SLOT_PREFIX = "rsai.slot.";

    private SquadTags() {}

    public static void tag(MobEntity mob, UUID owner, int slot) {
        mob.addCommandTag(MEMBER);
        mob.addCommandTag(ownerTag(owner));
        mob.addCommandTag(slotTag(slot));
        mob.setPersistent();
        mob.setCanPickUpLoot(false);
    }

    public static boolean isMember(Entity entity) {
        return entity.getCommandTags().contains(MEMBER);
    }

    public static boolean isOffspring(Entity entity) {
        return entity.getCommandTags().contains(OFFSPRING);
    }

    public static boolean isControlled(Entity entity) {
        return isMember(entity) || isOffspring(entity);
    }

    public static boolean isRetreating(Entity entity) {
        return entity.getCommandTags().contains(RETREATING);
    }

    public static void setRetreating(MobEntity mob, boolean retreating) {
        if (retreating) mob.addCommandTag(RETREATING);
        else mob.removeCommandTag(RETREATING);
    }

    public static void tagOffspring(MobEntity mob, UUID owner) {
        mob.addCommandTag(OFFSPRING);
        mob.addCommandTag(ownerTag(owner));
        mob.setCanPickUpLoot(false);
    }

    public static boolean isOwnedBy(Entity entity, UUID owner) {
        return owner != null && isControlled(entity) && entity.getCommandTags().contains(ownerTag(owner));
    }

    public static UUID owner(Entity entity) {
        for (String tag : entity.getCommandTags()) {
            if (tag.startsWith(OWNER_PREFIX)) {
                try {
                    return UUID.fromString(tag.substring(OWNER_PREFIX.length()));
                } catch (IllegalArgumentException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    public static int slot(Entity entity) {
        for (String tag : entity.getCommandTags()) {
            if (tag.startsWith(SLOT_PREFIX)) {
                try {
                    return Integer.parseInt(tag.substring(SLOT_PREFIX.length()));
                } catch (NumberFormatException ignored) {
                    return -1;
                }
            }
        }
        return -1;
    }

    public static boolean sameSquad(Entity first, Entity second) {
        UUID firstOwner = owner(first);
        return firstOwner != null && firstOwner.equals(owner(second));
    }

    private static String ownerTag(UUID owner) {
        return OWNER_PREFIX + owner;
    }

    private static String slotTag(int slot) {
        return SLOT_PREFIX + slot;
    }
}
