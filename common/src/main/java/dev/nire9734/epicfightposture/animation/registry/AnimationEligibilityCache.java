package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import java.util.function.Supplier;
import static dev.nire9734.epicfightposture.animation.registry.AnimationEligibility.*;

/** Bounded access-order model cache; no entity references, level, clock, or
 * transient execution conditions. Rebuild/reload/observation revision invalidates. */
public final class AnimationEligibilityCache {
    private final int capacity;
    private Stamp stamp;
    private Catalogue catalogue;
    private final LinkedHashMap<Context,Result> values=new LinkedHashMap<>(16,.75f,true);
    private long hits,misses,evictions,invalidations;
    public record Stats(int size,long hits,long misses,long evictions,long invalidations) {}
    public AnimationEligibilityCache(int capacity){
        if(capacity<1||capacity>4096)throw new IllegalArgumentException("cache capacity");
        this.capacity=capacity;
    }
    public synchronized Result get(Stamp next,Context context,Catalogue proofBook,
            Supplier<AnimationCandidateIndex.Search> discovery,ClipDigestReader digests){
        Objects.requireNonNull(next);Objects.requireNonNull(context);Objects.requireNonNull(proofBook);
        if(stamp!=null&&(next.generation()<stamp.generation()||next.generation()==stamp.generation()&&next.revision()<stamp.revision()))
            return AnimationEligibility.empty(next,context,proofBook,Outcome.STALE);
        if(stamp!=null&&stamp.equals(next)&&catalogue!=null&&proofBook.revision()<catalogue.revision())
            return AnimationEligibility.empty(next,context,proofBook,Outcome.STALE);
        if(!next.equals(stamp)||catalogue!=proofBook){values.clear();stamp=next;catalogue=proofBook;invalidations++;}
        Result prior=values.get(context);
        if(prior!=null){hits++;return prior;}
        misses++;
        Result r;
        try{
            r=AnimationEligibility.evaluate(next,context,proofBook,context.known()?discovery.get():null,digests);
        }catch(RuntimeException|LinkageError failure){
            return AnimationEligibility.empty(next,context,proofBook,Outcome.STALE);
        }
        // Transient unavailable or budget state should remain retriable,
        // not poison the model for the entire generation.
        if(r.outcome()!=Outcome.STALE&&r.outcome()!=Outcome.BUDGET&&r.outcome()!=Outcome.EVIDENCE_UNAVAILABLE){
            values.put(context,r);
            if(values.size()>capacity){values.remove(values.keySet().iterator().next());evictions++;}
        }
        return r;
    }
    public synchronized void clear(){values.clear();stamp=null;catalogue=null;invalidations++;}
    public synchronized Stats stats(){return new Stats(values.size(),hits,misses,evictions,invalidations);}
}
