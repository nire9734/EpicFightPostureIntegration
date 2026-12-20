package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.nire9734.epicfightposture.CataclysmParryCompatibility;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Exact defense predicates only. The real state, phase and sleep gates remain native. */
@Pseudo
@Mixin(targets = "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.IABossMonsters.Scylla.Scylla_Entity", remap = false)
public abstract class CataclysmScyllaParryMixin {
    @ModifyExpressionValue(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "INVOKE", target = "Lcom/github/L_Ender/cataclysm/entity/InternalAnimationMonster/IABossMonsters/Scylla/Scylla_Entity;CanParryState()Z"),
            remap = false, require = 0)
    private boolean efpi$scyllaCombatParry(boolean original, DamageSource source, float amount) {
        return CataclysmParryCompatibility.filter(original, (Entity)(Object)this, source,
                "efpi$scyllaCombatParry", "CAT_SCYLLA_ACCUMULATED_PARRY");
    }

    // The first attackTicks read in each audited hurt body is reached only
    // inside state 19 and feeds the upper bound of its combat-parry window.
    // Substitute the comparison operand, never the actual field or attack state.
    @ModifyExpressionValue(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "FIELD", target = "Lcom/github/L_Ender/cataclysm/entity/InternalAnimationMonster/IABossMonsters/Scylla/Scylla_Entity;attackTicks:I", opcode = 180, ordinal = 0),
            remap = false, require = 0)
    private int efpi$scyllaState19Parry(int original, DamageSource source, float amount) {
        if (original <= 1 || original >= 11) return original;
        return CataclysmParryCompatibility.filter(true, (Entity)(Object)this, source,
                "efpi$scyllaState19Parry", "CAT_SCYLLA_STATE19_PARRY") ? original : 11;
    }
}
