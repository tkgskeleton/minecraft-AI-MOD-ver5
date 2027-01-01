package dev.relentlesssquad.ai;

import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.Identifier;

/** Isolated temporary movement modifiers so one role never removes another effect. */
public final class TacticalSpeed {
    public static final Identifier SKELETON_REPOSITION = Identifier.of("relentless_squad_ai", "skeleton_reposition");
    public static final Identifier ZOMBIE_ESCORT = Identifier.of("relentless_squad_ai", "zombie_escort");
    public static final Identifier WITCH_RETREAT = Identifier.of("relentless_squad_ai", "witch_retreat");
    public static final Identifier DROWNED_SWIM = Identifier.of("relentless_squad_ai", "drowned_swim");

    private TacticalSpeed() {}

    public static void apply(MobEntity mob, Identifier id, double multiplier) {
        EntityAttributeInstance attribute = mob.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (attribute == null || attribute.hasModifier(id)) return;
        attribute.addTemporaryModifier(new EntityAttributeModifier(
                id, multiplier, EntityAttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }

    public static void remove(MobEntity mob, Identifier id) {
        EntityAttributeInstance attribute = mob.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (attribute != null) attribute.removeModifier(id);
    }
}
