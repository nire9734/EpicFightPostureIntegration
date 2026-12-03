package dev.nire9734.epicfightposture.client;

/** GUI-pixel layout for the independent player posture and nearby EF skill icons. */
public final class PvpHudLayout {
    public static final int WIDTH = 118;
    public static final int HEIGHT = 7;
    public static final int GAP = 4;
    public static final int ICON_GAP = 6;
    private PvpHudLayout() {}
    public static int barTop(int staminaY) { return staminaY - GAP - HEIGHT; }

    /** Shift a nearby icon group as a whole, preserving spacing inside that group. */
    public static int skillLift(int staminaX, int staminaY, int iconX, int iconY, int size) {
        int top = barTop(staminaY);
        if (iconX + size <= staminaX || iconX >= staminaX + WIDTH
                || iconY >= staminaY + 4 || iconY + size <= top - ICON_GAP) return 0;
        return Math.max(18, iconY + size + ICON_GAP - top);
    }
}
