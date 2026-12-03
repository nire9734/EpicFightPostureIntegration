package dev.nire9734.epicfightposture.mixin.client;

import dev.nire9734.epicfightposture.client.ClientPostureStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import yesman.epicfight.client.gui.screen.config.UISetupScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.client.gui.BattleModeGui;
import yesman.epicfight.config.ClientConfig;

@Mixin(value = BattleModeGui.class, remap = false)
public abstract class PvpPostureHudMixin {
    @Shadow private int sliding;
    
    @Unique private static final ResourceLocation EFPI$TEXTURE = new ResourceLocation("combat_evolution", "textures/gui/bossbar/ce_health_bar.png");

    @Inject(method = "renderStaminaBar", at = @At("TAIL"))
    private void efpi$drawPosture(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()
                || mc.options.hideGui || mc.screen instanceof UISetupScreen) return;
        var posture = ClientPostureStore.get(mc.player.getId(), mc.player.getUUID());
        if (posture == null) return;
        var pos = ClientConfig.getStaminaPosition(width, height);
        int x = pos.x, y = pos.y - 9;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(0, sliding, 0);
            graphics.blit(EFPI$TEXTURE, x, y, 118, 4, 6, 42, 74, 20, 256, 256);
            float ratio = posture.broken ? 1F : posture.percent();
            int texWidth = (int) (68 * ratio);
            int fillWidth = (int) (108 * ratio);
            if (fillWidth > 0 && texWidth > 0) {
                graphics.blit(EFPI$TEXTURE, x + 5, y, fillWidth, 4,
                        9, posture.broken ? 84 : 63, texWidth, 20, 256, 256);
            }
        } finally {
            graphics.pose().popPose();
        }
    }
}
