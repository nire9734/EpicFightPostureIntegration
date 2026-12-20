package dev.nire9734.epicfightposture.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.nire9734.epicfightposture.compat.LegendaryMonstersParryCompatibility;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Optional, exact call-site only; original predicate is evaluated by the native method. */
@Pseudo
@Mixin(targets = "net.miauczel.legendary_monsters.entity.AnimatedMonster.IAnimatedBoss.TheObliterator.TheObliteratorEntity", remap = false)
public abstract class LegendaryMonstersObliteratorParryMixin {
    @ModifyExpressionValue(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "INVOKE", target = "Lnet/miauczel/legendary_monsters/entity/AnimatedMonster/IAnimatedBoss/TheObliterator/TheObliteratorEntity;canParry()Z"),
            remap = false, require = 0)
    private boolean efpi$lmExecutionParry(boolean original, DamageSource source, float amount) {
        return LegendaryMonstersParryCompatibility.filter(original, (Entity) (Object) this, source,
                LegendaryMonstersParryCompatibility.OBLITERATOR);
    }
}
