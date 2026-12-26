package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.Action;

/**
 * Conservative admission for the already-supported native auto-humanoid path.
 * No new asset assignment, provider callbacks, playback, or terrain decisions.
 * A compatible registered native pair is not a full physical playback proof.
 */
final class NativeActionCoverage {
    record Clip(String id, SkeletonProfile rig, Set<String> tracks) {
        Clip { tracks = Set.copyOf(tracks); }
    }
    record Candidate(Action action, String id, Clip actor, Clip victim) {
        Candidate {
            Objects.requireNonNull(action);
            Objects.requireNonNull(id);
            Objects.requireNonNull(victim);
            if ((action == Action.GUARD_BREAK) != (actor == null))
                throw new IllegalArgumentException("pair role mismatch");
        }
    }
    enum Failure { NO_REGISTERED_ASSET, INCOMPATIBLE_BIND }
    record Decision(Map<Action,String> selected, Map<Action,Failure> missing) {
        Decision { selected=Map.copyOf(selected); missing=Map.copyOf(missing); }
        boolean supported(){return missing.isEmpty() && selected.size()==Action.values().length;}
    }

    static Decision evaluate(SkeletonProfile target, SkeletonProfile actorRig, String guard,
                             List<Candidate> candidates) {
        var selected=new EnumMap<Action,String>(Action.class);
        var missing=new EnumMap<Action,Failure>(Action.class);
        for(var action:Action.values()){
            var available=candidates.stream().filter(c->c.action()==action)
                    .filter(c->action!=Action.GUARD_BREAK || c.victim().id().equals(guard)).toList();
            var best=available.stream().filter(c->compatible(c.victim(),target)
                            && (c.actor()==null || compatible(c.actor(),actorRig)))
                    .min(Comparator.<Candidate>comparingInt(c->c.victim().rig().fingerprint()
                            .equals(target.fingerprint())?0:1).thenComparing(Candidate::id));
            if(best.isPresent())selected.put(action,best.get().id());
            else missing.put(action,available.isEmpty()?Failure.NO_REGISTERED_ASSET:Failure.INCOMPATIBLE_BIND);
        }
        return new Decision(selected,missing);
    }

    private static boolean compatible(Clip clip,SkeletonProfile target){
        if(clip==null||target==null||clip.rig()==null||clip.tracks().isEmpty())return false;
        var source=clip.rig();
        if(source.fingerprint().equals(target.fingerprint())){
            // Exact authored bind does not require a visual conversion basis.
            if(!SkeletonFeatures.of(source).geometryValid())return false;
        }else if(GuardBreakVisualPlan.structureIssue(source,target)!=null)return false;
        var sourceNames=new HashSet<String>();
        for(var bone:source.bones())sourceNames.add(bone.name());
        // structureIssue already establishes the source names on the target.
        return sourceNames.containsAll(clip.tracks());
    }
    private NativeActionCoverage(){}
}
