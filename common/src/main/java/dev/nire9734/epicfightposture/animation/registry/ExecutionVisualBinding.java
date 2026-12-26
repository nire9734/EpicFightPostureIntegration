package dev.nire9734.epicfightposture.animation.registry;

/** Server-adopted native pair identity for render-only correction.
 * This is not a reusable pair, target model certificate, or eligibility grant.
 */
public record ExecutionVisualBinding(String executorClip,String victimClip,String victimDigest) {
    public static final int MAX_ID=256;
    public ExecutionVisualBinding {
        if(!validId(executorClip)||!validId(victimClip)||executorClip.equals(victimClip)
                ||!AnimationEvidenceDigest.valid(victimDigest))
            throw new IllegalArgumentException("invalid native visual binding");
    }
    private static boolean validId(String id){
        return id!=null&&id.length()<=MAX_ID&&id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+");
    }
    public boolean matchesVictim(String clip,String digest){
        return victimClip.equals(clip)&&victimDigest.equals(digest);
    }
}
