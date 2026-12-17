package dev.nire9734.epicfightposture;

/** Entity-local, server-side rotation ownership for a confirmed victim clip. */
public final class ExecutionYawLease {
    private String clip;
    private float yaw;

    public boolean begin(String clip, float yaw) {
        clear();
        if (clip == null || !Float.isFinite(yaw)) return false;
        this.clip = clip;
        this.yaw = yaw;
        return true;
    }

    public boolean armed() { return clip != null; }
    public float yaw() { return yaw; }

    /** A different or ended clip, or an unlocked state, releases ownership. */
    public boolean retain(String activeClip, boolean locked) {
        if (!locked || clip == null || !clip.equals(activeClip)) {
            clear();
            return false;
        }
        return true;
    }

    public void clear() { clip = null; }
}
