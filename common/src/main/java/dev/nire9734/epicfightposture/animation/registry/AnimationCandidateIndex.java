package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.*;

/** Role-indexed discovery against one immutable inventory. No candidate authorizes playback. */
public final class AnimationCandidateIndex {
    public enum Status {
        EXACT_BIND, RETARGET_REQUIRED, OBSERVATION_ONLY, GEOMETRY_REVIEW,
        MISSING_TRACKS, CLIP_UNAVAILABLE, ATTACKER_UNVERIFIED, RETARGET_PLAN_DEFERRED
    }
    /** Exactly one of registeredPair/observedPair for a paired action. No synthetic CE keys. */
    public record Candidate(Action action, Asset victim, Asset attacker, Pair registeredPair,
                            ObservedPair observedPair, List<Role> evidence, SkeletonMatcher.Match match,
                            ClipRequirements victimClip, ClipRequirements attackerClip,
                            Status status, boolean nativeHint, String reason, RetargetPlan dimensionPlan,
                            RetargetPlan.TrackCoverage dimensionTracks) {
        public Candidate { evidence = List.copyOf(evidence); }
        public boolean preliminaryCandidate() {
            return status == Status.EXACT_BIND || status == Status.RETARGET_REQUIRED;
        }
    }
    public record Search(long generation, long revision, String targetSkeleton, String attackerSkeleton,
                         Map<Action,List<Candidate>> byAction, List<SkeletonMatcher.Match> skeletonAssessments,
                         int structurallyFiltered, boolean inventoryComplete) {
        public Search {
            EnumMap<Action,List<Candidate>> copy = new EnumMap<>(Action.class);
            for (Action action : Action.values()) copy.put(action, List.copyOf(byAction.getOrDefault(action,List.of())));
            byAction = Collections.unmodifiableMap(copy);
            skeletonAssessments = List.copyOf(skeletonAssessments);
        }
        public List<Candidate> candidates(Action action) {
            return byAction.getOrDefault(action,List.of()).stream().filter(Candidate::preliminaryCandidate).toList();
        }
        public boolean allThreePreliminary() {
            return Arrays.stream(Action.values()).allMatch(action -> !candidates(action).isEmpty());
        }
        // No eligibility method: this is not the ELIGIBILITY.1 decision.
    }
    private record Guard(Asset asset, List<Role> roles) {}
    private record Bundle(Asset victim, Asset attacker, Pair pair, ObservedPair observed) {
        Action action() { return pair != null ? pair.action() : observed.action(); }
    }
    private record PairSignature(Action action,String attacker,String victim,double x,double y,double z,float yaw,int ticks) {
        static PairSignature of(Pair p) {
            return new PairSignature(p.action(),p.attackerId(),p.victimId(),p.x(),p.y(),p.z(),p.yaw(),p.ticks());
        }
        static PairSignature of(ObservedPair p) {
            return new PairSignature(p.action(),p.attackerId(),p.victimId(),p.x(),p.y(),p.z(),p.yaw(),p.ticks());
        }
    }
    private static final int MAX_CANDIDATES=512,MAX_CACHED_CLIPS=2048;
    private final Snapshot snapshot;
    private final SkeletonMatchIndex skeletons;
    private final ClipRequirements.Reader reader;
    private final Map<String,List<Guard>> guards = new HashMap<>();
    private final Map<String,List<Bundle>> pairs = new HashMap<>();
    private final Map<String,ClipRequirements> clips = new LinkedHashMap<>(16,.75f,true);
    private final Map<PairSignature,Set<Source>> observedSources = new HashMap<>();

    public AnimationCandidateIndex(Snapshot snapshot, ClipRequirements.Reader reader) {
        this.snapshot = Objects.requireNonNull(snapshot); this.reader = Objects.requireNonNull(reader);
        skeletons = new SkeletonMatchIndex(snapshot);
        Map<String,List<Role>> guardRoles = new TreeMap<>();
        for (Role role : snapshot.roles()) if (role.action() == Action.GUARD_BREAK)
            guardRoles.computeIfAbsent(role.assetId(), ignored -> new ArrayList<>()).add(role);
        for (var entry : guardRoles.entrySet()) {
            var asset = snapshot.assets().get(entry.getKey());
            if (asset != null) guards.computeIfAbsent(asset.skeleton(), ignored -> new ArrayList<>())
                    .add(new Guard(asset,List.copyOf(entry.getValue())));
        }
        for (Pair pair : snapshot.pairs()) addBundle(pair.attackerId(),pair.victimId(),pair,null);
        for (ObservedPair pair : snapshot.observedPairs()) {
            addBundle(pair.attackerId(),pair.victimId(),null,pair);
            observedSources.computeIfAbsent(PairSignature.of(pair),ignored->new HashSet<>()).add(pair.victimSource());
        }
    }
    private void addBundle(String attackerId,String victimId,Pair pair,ObservedPair observed) {
        var attacker = snapshot.assets().get(attackerId); var victim = snapshot.assets().get(victimId);
        if (attacker != null && victim != null)
            pairs.computeIfAbsent(victim.skeleton(), ignored -> new ArrayList<>())
                    .add(new Bundle(victim,attacker,pair,observed));
    }

    /** Target and executor geometry are evaluated separately. Executor may be unknown. */
    public synchronized Search search(SkeletonProfile target,SkeletonProfile executor,Source nativeSource) {
        var matches = skeletons.search(target);
        var executorFeatures = executor == null ? null : SkeletonFeatures.of(executor);
        boolean attackerGeometry = executorFeatures != null && executorFeatures.geometryValid() && executorFeatures.extent()>0;
        Set<String> attackerJoints = executor == null ? Set.of() : jointNames(executor);
        EnumMap<Action,List<Candidate>> results = new EnumMap<>(Action.class);
        for (Action action : Action.values()) results.put(action,new ArrayList<>());
        int evaluated=0; boolean truncated=false;
        scan: for (var match : matches.candidates()) {
            var guardEntries=guards.getOrDefault(match.source(),List.of());
            var pairEntries=pairs.getOrDefault(match.source(),List.of());
            if(guardEntries.isEmpty() && pairEntries.isEmpty()) continue;
            RetargetPlan.Build dimensionBuild=null;
            if (match.status()!=SkeletonMatcher.Status.EXACT_BIND && !match.geometryReviewRequired()) {
                var reference=snapshot.skeletons().get(match.source());
                dimensionBuild=reference==null?new RetargetPlan.Build(RetargetPlan.BuildStatus.STRUCTURE_UNSUPPORTED,
                        null,"reference skeleton unavailable"):RetargetPlan.prepare(reference,target);
            }
            // One dimension plan per source/target correspondence, not per clip or pair.
            for (Guard guard : guardEntries) {
                if(evaluated++>=MAX_CANDIDATES){truncated=true;break scan;}
                boolean nativeHint = nativeSource != null && nativeSource.skeleton().equals(target.fingerprint())
                        && guard.roles().stream().anyMatch(role -> role.evidence()==Evidence.PATCH_OBSERVED
                        && nativeSource.equals(role.source()));
                results.get(Action.GUARD_BREAK).add(evaluate(Action.GUARD_BREAK,guard.asset(),null,null,null,
                        guard.roles(),match,nativeHint,executor,attackerGeometry,attackerJoints,dimensionBuild));
            }
            for (Bundle bundle : pairEntries) {
                if(evaluated++>=MAX_CANDIDATES){truncated=true;break scan;}
                boolean nativeHint = nativeSource != null && nativeSource.skeleton().equals(target.fingerprint())
                        && bundle.pair()!=null
                        && observedSources.getOrDefault(PairSignature.of(bundle.pair()),Set.of()).contains(nativeSource);
                results.get(bundle.action()).add(evaluate(bundle.action(),bundle.victim(),bundle.attacker(),
                        bundle.pair(),bundle.observed(),List.of(),match,nativeHint,executor,attackerGeometry,attackerJoints,dimensionBuild));
            }
        }
        Comparator<Candidate> order = Comparator.comparingInt((Candidate c) -> switch(c.status()) {
            case EXACT_BIND -> 0; case RETARGET_REQUIRED -> 1; case OBSERVATION_ONLY -> 2; default -> 3;
        }).thenComparing(c -> !c.nativeHint())
                .thenComparing(Comparator.comparingDouble((Candidate c)->c.match().score()).reversed())
                .thenComparing(c->c.victim().id())
                .thenComparing(c->c.attacker()==null?"":c.attacker().id())
                .thenComparing(c->c.registeredPair()==null?"":c.registeredPair().toString())
                .thenComparing(c->c.observedPair()==null?"":c.observedPair().toString());
        results.values().forEach(list -> list.sort(order));
        return new Search(snapshot.generation(),snapshot.revision(),target.fingerprint(),
                executor==null?null:executor.fingerprint(),results,matches.assessments(),matches.structurallyFiltered(),snapshot.inventoryComplete()&&!truncated);
    }
    private Candidate evaluate(Action action,Asset victim,Asset attacker,Pair pair,ObservedPair observation,
                               List<Role> evidence,SkeletonMatcher.Match match,boolean nativeHint,
                               SkeletonProfile executor,boolean attackerGeometry,Set<String> attackerJoints,
                               RetargetPlan.Build dimensionBuild) {
        ClipRequirements v = ClipRequirements.unavailable("not inspected"), a = null;
        Status status;
        String reason;
        RetargetPlan dimensionPlan=dimensionBuild!=null && dimensionBuild.ready()?dimensionBuild.plan():null;
        RetargetPlan.TrackCoverage dimensionTracks=null;
        if (match.geometryReviewRequired()) {
            status=Status.GEOMETRY_REVIEW; reason="bind geometry needs review";
        } else if (attacker!=null && (!attackerGeometry || !attacker.skeleton().equals(executor.fingerprint()))) {
            // Do not retarget player-side animation independently. PAIR.1 owns that work.
            status=Status.ATTACKER_UNVERIFIED; reason="attacker bind skeleton not verified exact";
        } else if (match.status()!=SkeletonMatcher.Status.EXACT_BIND && dimensionPlan==null) {
            status=Status.RETARGET_PLAN_DEFERRED;
            reason=dimensionBuild==null?"dimension plan unavailable":dimensionBuild.reason();
        } else {
            v=clip(victim);
            if (attacker!=null) a=clip(attacker);
            if (v.state()!=ClipRequirements.State.AVAILABLE || (a!=null && a.state()!=ClipRequirements.State.AVAILABLE)) {
                status=Status.CLIP_UNAVAILABLE; reason="clip tracks unavailable or invalid";
            } else if (!match.correspondence().keySet().containsAll(v.tracks())
                    || (a!=null && !attackerJoints.containsAll(a.tracks()))) {
                status=Status.MISSING_TRACKS; reason="unmapped or unknown animated joint";
            } else if (dimensionPlan!=null && !(dimensionTracks=dimensionPlan.checkTracks(v.tracks())).complete()) {
                status=Status.MISSING_TRACKS; reason="dimension plan does not cover animated joints";
            } else if (observation!=null) {
                status=Status.OBSERVATION_ONLY; reason="dynamic native result has no reusable provider binding";
            } else {
                status=match.status()==SkeletonMatcher.Status.EXACT_BIND?Status.EXACT_BIND:Status.RETARGET_REQUIRED;
                reason="preliminary track coverage only; provider, motion, events, pair/contact and playback unverified";
            }
        }
        return new Candidate(action,victim,attacker,pair,observation,evidence,match,v,a,status,nativeHint,reason,
                dimensionPlan,dimensionTracks);
    }
    private static Set<String> jointNames(SkeletonProfile profile) {
        Set<String> names = new HashSet<>();
        for (var bone : profile.bones()) names.add(bone.name());
        return names;
    }
    private ClipRequirements clip(Asset asset) {
        ClipRequirements result=clips.computeIfAbsent(asset.id(), ignored -> {
            try {
                var facts=reader.read(asset);
                return facts==null?ClipRequirements.unavailable("reader returned no facts"):facts;
            } catch(RuntimeException | LinkageError failure) {
                return ClipRequirements.unavailable("reader failed");
            }
        });
        if(clips.size()>MAX_CACHED_CLIPS)clips.remove(clips.keySet().iterator().next());
        return result;
    }
}

