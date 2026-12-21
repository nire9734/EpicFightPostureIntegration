package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationCandidateIndex.*;

/** Model-level compatibility only. Never reads terrain, distance, actor state,
 * held weapon, or activates gameplay. Server is the decision owner. */
public final class AnimationEligibility {
    public enum Outcome { ELIGIBLE, NOT_ELIGIBLE, UNKNOWN_MODEL, STALE, EVIDENCE_UNAVAILABLE, INVENTORY_INCOMPLETE, BUDGET }
    public enum Mode { NATIVE, DIRECT, RETARGET }
    public enum Policy { PRESERVE_NATIVE, REVIEWED_COMPLEMENT, MANAGED }
    public enum State { NO_CANDIDATE, TRANSFORM_UNVERIFIED, PLAYBACK_UNVERIFIED, VERIFIED, BUDGET }
    public enum Check { PROVIDER_PERMISSION, GEOMETRY_TRANSFORM, SUPPORT, EVENTS, PAIR_CONTACT,
        PHYSICAL_MOTION, LIFECYCLE, SERVER_PLAYBACK, CLIENT_PLAYBACK, NATIVE_COMPATIBILITY }
    public record Stamp(long generation,long revision) {
        public Stamp {if(generation<0||revision<0)throw new IllegalArgumentException("invalid registry stamp");}
    }
    /** Model digests attest actual mesh/bind/resource geometry, not AABB or
     * name. Provider digest covers versions, event metadata, policy and
     * supported executor variants; not the currently held item. */
    public record Context(Source target,Source executor,String targetModel,String executorModel,
                          String providerManifest,Policy policy) {
        public Context {
            Objects.requireNonNull(target);Objects.requireNonNull(executor);Objects.requireNonNull(policy);
            if(!validSource(target)||!validSource(executor)||!AnimationEvidenceDigest.valid(target.skeleton())||!AnimationEvidenceDigest.valid(executor.skeleton())
                    ||!optionalDigest(targetModel)||!optionalDigest(executorModel)||!optionalDigest(providerManifest))
                throw new IllegalArgumentException("invalid context");
        }
        public boolean known(){return targetModel!=null&&executorModel!=null&&providerManifest!=null;}
    }
    /** Exact choice identity includes concrete type placement and observed
     * source scope, not just animation ID or similarity score. */
    public record Choice(Action action,Asset victim,Asset attacker,Pair pair,ObservedPair observation,
                         AnimationCandidateIndex.Status status,boolean nativeHint) {
        static Choice of(Candidate c){return new Choice(c.action(),c.victim(),c.attacker(),c.registeredPair(),c.observedPair(),c.status(),c.nativeHint());}
        public String digest(){
            var d=new AnimationEvidenceDigest().put("EFPI/choice/1").put(action.name()).put(status.name()).put(nativeHint?1:0);
            asset(d,victim);asset(d,attacker);
            if(pair!=null){d.put(1).put(pair.typeId()).put(pair.x()).put(pair.y()).put(pair.z()).put(pair.yaw()).put(pair.ticks());}
            else if(observation!=null){
                d.put(2).put(observation.x()).put(observation.y()).put(observation.z()).put(observation.yaw()).put(observation.ticks());
                source(d,observation.attackerSource());source(d,observation.victimSource());
            }else d.put(0);
            return d.finish();
        }
    }
    public record ProofKey(Context context,Choice choice) {
        public ProofKey {Objects.requireNonNull(context);Objects.requireNonNull(choice);}
    }
    /** Reviewed provider evidence, not an auto-certificate. Exact plain clip
     * content digests must match the live inventory. proofDigest covers
     * validated transformed channels, event/pose/pair/lifecycle evidence. */
    public record Proof(Mode mode,String victimClip,String attackerClip,String proofDigest,Set<Check> checks) {
        public Proof {
            Objects.requireNonNull(mode);checks=Set.copyOf(checks);
            if(!AnimationEvidenceDigest.valid(victimClip)||!optionalDigest(attackerClip)||!AnimationEvidenceDigest.valid(proofDigest))
                throw new IllegalArgumentException("invalid proof digest");
        }
    }
    /** Immutable trusted review catalogue. No client packets can install it.
     * Cache invalidates on catalogue object replacement even with same revision. */
    public record Catalogue(long revision,Map<ProofKey,Proof> proofs) {
        public Catalogue {
            if(revision<0||proofs==null||proofs.size()>8192)throw new IllegalArgumentException("catalogue budget");
            proofs=Map.copyOf(proofs);
        }
    }
    @FunctionalInterface public interface ClipDigestReader { String digest(Asset asset); }
    public record Selection(Choice choice,Proof proof) {}
    public record ActionResult(State state,Selection selection,String reason,int candidatesChecked,boolean assetExists,boolean transformVerified) {}
    public record Result(Stamp stamp,Context context,long catalogueRevision,Outcome outcome,Map<Action,ActionResult> actions) {
        public Result {
            actions=Map.copyOf(actions);
        }
        public boolean eligible(){return outcome==Outcome.ELIGIBLE&&Arrays.stream(Action.values())
                .allMatch(a->actions.containsKey(a)&&actions.get(a).state()==State.VERIFIED&&actions.get(a).selection()!=null);}
    }
    private static final int MAX_CHECKS=1024;
    private static final EnumSet<Check> COMMON=EnumSet.of(Check.PROVIDER_PERMISSION,Check.GEOMETRY_TRANSFORM,
            Check.SUPPORT,Check.EVENTS,Check.LIFECYCLE,Check.SERVER_PLAYBACK,Check.CLIENT_PLAYBACK,Check.NATIVE_COMPATIBILITY);
    private AnimationEligibility(){}
    public static Result evaluate(Stamp expected,Context context,Catalogue catalogue,Search search,ClipDigestReader digests){
        Objects.requireNonNull(expected);Objects.requireNonNull(context);Objects.requireNonNull(catalogue);
        if(!context.known())return empty(expected,context,catalogue,Outcome.UNKNOWN_MODEL);
        if(search==null||digests==null||search.generation()!=expected.generation()||search.revision()!=expected.revision()
                ||!context.target().skeleton().equals(search.targetSkeleton())
                ||!context.executor().skeleton().equals(search.attackerSkeleton()))
            return empty(expected,context,catalogue,Outcome.STALE);
        EnumMap<Action,ActionResult> results=new EnumMap<>(Action.class);
        // Read shortlisted proof-backed assets once per evaluation, including negative results.
        Map<Asset,Optional<String>> actual=new HashMap<>();int total=0;
        boolean budget=false,unavailable=false;
        for(Action action:Action.values()){
            State best=State.NO_CANDIDATE;String reason="no compatible inventory candidate";Selection selected=null;int checked=0;boolean assetExists=false,transformVerified=false;
            for(var c:search.byAction().getOrDefault(action,List.of())){
                if(total>=MAX_CHECKS){budget=true;break;}total++;checked++;assetExists=true;
                var choice=Choice.of(c);
                if(!isCandidate(c,context)){
                    if(best==State.NO_CANDIDATE){best=State.TRANSFORM_UNVERIFIED;reason=c.reason();}
                    continue;
                }
                Proof proof=catalogue.proofs().get(new ProofKey(context,choice));
                if(proof==null||!proof.checks().contains(Check.GEOMETRY_TRANSFORM)){
                    if(best==State.NO_CANDIDATE||best==State.TRANSFORM_UNVERIFIED){best=State.TRANSFORM_UNVERIFIED;reason="no exact transform review";}
                    continue;
                }
                String victimDigest=read(c.victim(),digests,actual);
                String attackerDigest=c.attacker()==null?null:read(c.attacker(),digests,actual);
                if(victimDigest==null||c.attacker()!=null&&attackerDigest==null){
                    unavailable=true;
                    if(best==State.NO_CANDIDATE||best==State.TRANSFORM_UNVERIFIED){best=State.TRANSFORM_UNVERIFIED;reason="live clip content unavailable";}
                    continue;
                }
                if(!modeAllowed(c,context,proof.mode())||!proof.victimClip().equals(victimDigest)
                        ||!Objects.equals(proof.attackerClip(),attackerDigest)){
                    if(best==State.NO_CANDIDATE||best==State.TRANSFORM_UNVERIFIED){best=State.TRANSFORM_UNVERIFIED;reason="transform proof scope/content mismatch";}
                    continue;
                }
                transformVerified=true;
                if(!proof.checks().containsAll(COMMON)
                        ||(action!=Action.GUARD_BREAK&&(!proof.checks().contains(Check.PAIR_CONTACT)||!proof.checks().contains(Check.PHYSICAL_MOTION)))){
                    best=State.PLAYBACK_UNVERIFIED;reason="provider, playback or pair review missing";continue;
                }
                var option=new Selection(choice,proof);
                if(selected==null||priority(option)<priority(selected))selected=option;
                if(proof.mode()==Mode.NATIVE)break; // first verified native in existing deterministic search order
            }
            if(selected!=null){best=State.VERIFIED;reason="exact content and reviewed conditions";}
            else if(budget){best=State.BUDGET;reason="candidate review budget";}
            results.put(action,new ActionResult(best,selected,reason,checked,assetExists,transformVerified));
        }
        boolean all=results.values().stream().allMatch(r->r.state()==State.VERIFIED);
        // A truncated search may omit a preferred native option; do not certify it.
        return new Result(expected,context,catalogue.revision(),budget?Outcome.BUDGET:!search.inventoryComplete()?Outcome.INVENTORY_INCOMPLETE:all?Outcome.ELIGIBLE:unavailable?Outcome.EVIDENCE_UNAVAILABLE:Outcome.NOT_ELIGIBLE,results);
    }
    static Result empty(Stamp s,Context c,Catalogue cat,Outcome outcome){
        return new Result(s,c,cat.revision(),outcome,Map.of());
    }
    private static boolean isCandidate(Candidate c,Context ctx){
        if(c.preliminaryCandidate())return true;
        // Dynamic observed pair may be preserved on the *exact* native pair,
        // but cannot be retargeted or exported as a reusable CE type.
        return c.status()==AnimationCandidateIndex.Status.OBSERVATION_ONLY&&c.observedPair()!=null
                &&ctx.target().equals(c.observedPair().victimSource())&&ctx.executor().equals(c.observedPair().attackerSource())
                &&c.victim().skeleton().equals(ctx.target().skeleton())
                &&c.attacker()!=null&&c.attacker().skeleton().equals(ctx.executor().skeleton());
    }
    private static boolean modeAllowed(Candidate c,Context ctx,Mode mode){
        if(mode==Mode.NATIVE)return (c.nativeHint()&&c.status()==AnimationCandidateIndex.Status.EXACT_BIND)
                ||(c.status()==AnimationCandidateIndex.Status.OBSERVATION_ONLY&&isCandidate(c,ctx));
        if(ctx.policy()==Policy.PRESERVE_NATIVE||c.observedPair()!=null)return false;
        return mode==Mode.DIRECT?c.status()==AnimationCandidateIndex.Status.EXACT_BIND:
                c.status()==AnimationCandidateIndex.Status.RETARGET_REQUIRED&&c.dimensionPlan()!=null&&c.dimensionTracks()!=null&&c.dimensionTracks().complete();
    }
    private static int priority(Selection s){return switch(s.proof().mode()){case NATIVE->0;case DIRECT->1;case RETARGET->2;};}
    private static String read(Asset a,ClipDigestReader reader,Map<Asset,Optional<String>> cache){
        return cache.computeIfAbsent(a,k->{
            try{String d=reader.digest(k);return AnimationEvidenceDigest.valid(d)?Optional.of(d):Optional.empty();}
            catch(RuntimeException|LinkageError ex){return Optional.empty();}
        }).orElse(null);
    }
    private static boolean validSource(Source s){
        return s.entityId()!=null&&!s.entityId().isBlank()&&s.entityId().length()<=512
                &&s.patchClass()!=null&&!s.patchClass().isBlank()&&s.patchClass().length()<=512;
    }
    private static boolean optionalDigest(String d){return d==null||AnimationEvidenceDigest.valid(d);}
    private static void asset(AnimationEvidenceDigest d,Asset a){
        if(a==null)d.put(0);else d.put(1).put(a.id()).put(a.skeleton()).put(a.animationClass());
    }
    private static void source(AnimationEvidenceDigest d,Source s){d.put(s.entityId()).put(s.patchClass()).put(s.skeleton());}
}
