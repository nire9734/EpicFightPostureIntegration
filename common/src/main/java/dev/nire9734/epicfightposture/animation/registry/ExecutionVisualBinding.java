package dev.nire9734.epicfightposture.animation.registry;

import java.util.UUID;

/** Server-adopted native pair identity for render-only correction.
 * This is not a reusable pair, target model certificate, or eligibility grant.
 */
public record ExecutionVisualBinding(String executorClip,String victimClip,String victimDigest,Executor executor) {
    public static final int MAX_ID=256;
    public record Executor(int entityId,UUID uuid,String digest) {
        public Executor {
            if(entityId<0||uuid==null||!AnimationEvidenceDigest.valid(digest))
                throw new IllegalArgumentException("invalid executor proof");
        }
    }
    public ExecutionVisualBinding(String executorClip,String victimClip,String victimDigest){
        this(executorClip,victimClip,victimDigest,null);
    }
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
    public boolean matchesExecutor(int id,UUID uuid,String clip,String digest){
        return executor!=null&&executor.entityId()==id&&executor.uuid().equals(uuid)
                &&executorClip.equals(clip)&&executor.digest().equals(digest);
    }
    public ExecutionVisualBinding withExecutor(int id,UUID uuid,String digest){
        return new ExecutionVisualBinding(executorClip,victimClip,victimDigest,new Executor(id,uuid,digest));
    }
}
