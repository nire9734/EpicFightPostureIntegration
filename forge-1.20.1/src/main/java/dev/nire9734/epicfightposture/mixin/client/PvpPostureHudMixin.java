package dev.nire9734.epicfightposture.mixin.client;

import dev.nire9734.epicfightposture.client.ClientPostureStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import dev.nire9734.epicfightposture.client.PvpHudLayout;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillContainer;
import org.spongepowered.asm.mixin.injection.Redirect;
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
    

    @Inject(method = "renderStaminaBar", at = @At("TAIL"))
    private void efpi$drawPosture(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()
                || mc.options.hideGui || mc.screen instanceof UISetupScreen) return;
        var posture = ClientPostureStore.get(mc.player.getId(), mc.player.getUUID());
        if (posture == null) return;
        var pos = ClientConfig.getStaminaPosition(width, height);
        int x = pos.x, y = PvpHudLayout.barTop(pos.y);
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(0, sliding, 0);
            int w = PvpHudLayout.WIDTH, h = PvpHudLayout.HEIGHT;
            // Opaque dark track and strong gold fill remain legible over any terrain.
            graphics.fill(x, y, x + w, y + h, 0xFF151517);
            graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF4B4540);
            int fill = Math.round((w - 4) * (posture.broken ? 1F : posture.percent()));
            if (fill > 0) {
                graphics.fill(x + 2, y + 2, x + 2 + fill, y + h - 2,
                        posture.broken ? 0xFFE65252 : 0xFFF7D36C);
                graphics.fill(x + 2, y + 2, x + 2 + fill, y + 3,
                        posture.broken ? 0xFFFF9696 : 0xFFFFE9AC);
            }
        } finally {
            graphics.pose().popPose();
        }
    }

    @Redirect(method = "renderNormalSkills", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/skill/Skill;drawOnGui(Lyesman/epicfight/client/gui/BattleModeGui;Lyesman/epicfight/skill/SkillContainer;Lnet/minecraft/client/gui/GuiGraphics;FFF)V"))
    private void efpi$offsetPassive(Skill skill, BattleModeGui gui, SkillContainer container,
            GuiGraphics graphics, float x, float y, float tick) {
        Minecraft mc = Minecraft.getInstance();
        int width = mc.getWindow().getGuiScaledWidth(), height = mc.getWindow().getGuiScaledHeight();
        int anchorX = ClientConfig.passiveBaseX.positionGetter.apply(width, ClientConfig.passiveX);
        int anchorY = ClientConfig.passiveBaseY.positionGetter.apply(height, ClientConfig.passiveY);
        skill.drawOnGui(gui, container, graphics, x, y - efpi$skillLift(anchorX, anchorY, 24), tick);
    }

    @Redirect(method = "renderWeaponInnateSkill", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/skill/Skill;drawOnGui(Lyesman/epicfight/client/gui/BattleModeGui;Lyesman/epicfight/skill/SkillContainer;Lnet/minecraft/client/gui/GuiGraphics;FFF)V"))
    private void efpi$offsetInnate(Skill skill, BattleModeGui gui, SkillContainer container,
            GuiGraphics graphics, float x, float y, float tick) {
        skill.drawOnGui(gui, container, graphics, x, y - efpi$skillLift((int) x, (int) y, 32), tick);
    }

    @Unique
    private static int efpi$skillLift(int x, int y, int iconSize) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || ClientPostureStore.get(mc.player.getId(), mc.player.getUUID()) == null) return 0;
        var pos = ClientConfig.getStaminaPosition(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        return PvpHudLayout.skillLift(pos.x, pos.y, x, y, iconSize);
    }
}
