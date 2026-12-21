package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** Provider-reviewed external heading (degrees in EF convention), not bone
 * root rotation. Camera/head input is deliberately absent. */
public final class ExecutionHeading {
    public record Key(double time,double offset) {
        public Key {
            if(!Double.isFinite(time)||time<0||!Double.isFinite(offset)||Math.abs(offset)>1440)
                throw new IllegalArgumentException("invalid heading key");
        }
    }
    public record Track(double base,List<Key> offsets) {
        public Track {
            if(!Double.isFinite(base)||Math.abs(base)>10000||offsets==null||offsets.size()<2||offsets.size()>4096)
                throw new IllegalArgumentException("invalid heading track");
            offsets=List.copyOf(offsets);double last=-1;
            for(var k:offsets){if(k.time()<=last)throw new IllegalArgumentException("nonmonotonic heading");last=k.time();}
            if(offsets.get(0).time()!=0||offsets.get(0).offset()!=0)
                throw new IllegalArgumentException("base must be confirmed initial heading");
        }
        public double duration(){return offsets.get(offsets.size()-1).time();}
        /** Continuous unwrapped authored turns; no shortest-path clamping. */
        public double at(double time){
            if(!Double.isFinite(time)||time<0||time>duration())throw new IllegalArgumentException("heading time");
            int l=0,r=offsets.size()-1;
            while(r-l>1){int m=(l+r)/2;if(offsets.get(m).time()<=time)l=m;else r=m;}
            Key a=offsets.get(l),b=offsets.get(r);
            return base+a.offset()+(b.offset()-a.offset())*(time-a.time())/(b.time()-a.time());
        }
    }
    /** Immutable sequence for future SYNC adapter; previous/current retain
     * unwrapped intended turns. No camera/pitch mutation. */
    public record Angles(double previousAttacker,double attacker,double previousVictim,double victim) {}
    private ExecutionHeading(){}
}
