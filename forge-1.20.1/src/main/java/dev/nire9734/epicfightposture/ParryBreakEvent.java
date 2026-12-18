package dev.nire9734.epicfightposture;

import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** The original setParried event carries a one-use, newly confirmed mob-break receipt. */
public interface ParryBreakEvent {
    LivingEntityPatch<?> efpi$takeConfirmedBreakPatch();
}
