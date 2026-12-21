package dev.nire9734.epicfightposture.animation.registry;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Stable content digest independent of EF numeric registration order. Plain
 * TRS only: does not attest event callbacks, provider code or model mesh. */
public final class AnimationEvidenceDigest {
    private final MessageDigest digest;
    public AnimationEvidenceDigest(){
        try{digest=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    public AnimationEvidenceDigest put(String value){
        byte[] b=Objects.requireNonNull(value).getBytes(StandardCharsets.UTF_8);
        put(b.length);digest.update(b);return this;
    }
    public AnimationEvidenceDigest put(int value){
        digest.update((byte)(value>>>24));digest.update((byte)(value>>>16));digest.update((byte)(value>>>8));digest.update((byte)value);return this;
    }
    public AnimationEvidenceDigest put(long v){return put((int)(v>>>32)).put((int)v);}
    public AnimationEvidenceDigest put(float v){return put(Float.floatToIntBits(v));}
    public AnimationEvidenceDigest put(double v){return put(Double.doubleToLongBits(v));}
    public String finish(){return HexFormat.of().formatHex(digest.digest());}
    public static boolean valid(String s){return s!=null&&s.length()==64&&s.chars().allMatch(c->c>='0'&&c<='9'||c>='a'&&c<='f');}
    public static String clip(PoseRetargeter.Clip clip){
        var d=new AnimationEvidenceDigest().put("EFPI/plain-trs/1").put(clip.skeleton()).put(clip.seconds()).put(clip.tracks().size());
        for(var entry:new TreeMap<>(clip.tracks()).entrySet()){
            d.put(entry.getKey()).put(entry.getValue().size());
            for(var k:entry.getValue()){
                var p=k.translation();var q=k.rotation();var s=k.scale();
                d.put(k.time()).put(p.x()).put(p.y()).put(p.z()).put(q.x()).put(q.y()).put(q.z()).put(q.w())
                        .put(s.x()).put(s.y()).put(s.z());
            }
        }
        return d.finish();
    }
}
