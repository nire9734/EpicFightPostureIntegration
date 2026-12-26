package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.PostureExecutionEligibility;
import dev.nire9734.epicfightposture.animation.GolemAnimations;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionHitAnimation;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionAttackAnimation;
import yesman.epicfight.api.animation.AnimationClip;
import net.minecraft.core.registries.BuiltInRegistries;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.util.*;

/** Read-only server inventory. Clip loading is bounded to stock admission assets and explicit discovery; no playback or additional CE callbacks. */
public final class RuntimeAnimationRegistry {
    private static final boolean RUNTIME_DIAGNOSTICS=Boolean.getBoolean("efpi.runtimeDiagnostics");
    private static int nativeDecisionLogs;
    private static long generation;
    private static AnimationAssetRegistry registry = new AnimationAssetRegistry(0);
    private static final Map<Armature, SkeletonProfile> skeletonCache = new WeakHashMap<>();
    private static final Set<LivingEntityPatch<?>> observed = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean active;
    private static AnimationCandidateIndex candidateIndex;
    private static long indexRevision = -1;
    private static final AnimationEligibilityCache eligibilityCache = new AnimationEligibilityCache(512);
    private static final Map<AnimationAssetRegistry.Asset,Optional<String>> clipDigests = new LinkedHashMap<>(16,.75f,true);
    private static long digestRevision=-1;
    private record VisualDigest(AnimationClip clip,Armature rig,String digest) {}
    private static final Map<StaticAnimation,VisualDigest> visualDigests=new IdentityHashMap<>();

    // Bounded stock-only baseline; not the expanding discovery/observed-pair index.
    private static final List<NativeActionCoverage.Candidate> nativeCandidates=new ArrayList<>();
    private static final Set<ExecutionTypeManager.Type> nativeStockSeen=Collections.newSetFromMap(new IdentityHashMap<>());
    private static SkeletonProfile nativeActorRig;
    private static boolean nativeInventoryReady;
    private record NativeKey(String skeleton,String guard) {}
    private static final Map<NativeKey,NativeActionCoverage.Decision> nativeCoverage=new LinkedHashMap<>(16,.75f,true);
    public enum NativeStatus { READY, PENDING, GUARD_BREAK_UNAVAILABLE, EXECUTION_UNAVAILABLE, ASSASSINATION_UNAVAILABLE, INCOMPATIBLE_BIND }

    private RuntimeAnimationRegistry() {}

    public static synchronized AnimationAssetRegistry.Snapshot snapshot() { return registry.snapshot(); }

    public static synchronized void clear() {
        active = false;
        registry = new AnimationAssetRegistry(++generation);
        skeletonCache.clear();
        nativeCandidates.clear(); nativeStockSeen.clear(); nativeCoverage.clear(); nativeDecisionLogs=0; nativeActorRig=null; nativeInventoryReady=false;
        observed.clear();
        candidateIndex = null;
        indexRevision = -1;
        eligibilityCache.clear(); clipDigests.clear(); digestRevision=-1;visualDigests.clear();
    }

    /** Called after EF and CE server loading / datapack reload. */
    public static synchronized void rebuild() {
        clear();
        active = true;
        boolean complete = true;
        try {
            for (var entry : AnimationManager.getInstance().getAnimations(a -> true).entrySet()) {
                try {
                    if (!collect(entry.getValue())) registry.reject();
                } catch (RuntimeException | LinkageError failure) { registry.reject(); }
            }
            // Known EF-declared roles, not inferred from a filename or animation class.
            for (var guard : Arrays.<AssetAccessor<? extends StaticAnimation>>asList(Animations.BIPED_COMMON_NEUTRALIZED, Animations.ENDERMAN_NEUTRALIZED,
                    Animations.VEX_NEUTRALIZED, Animations.SPIDER_NEUTRALIZED, Animations.DRAGON_NEUTRALIZED,
                    Animations.WITHER_NEUTRALIZED)) {
                try {
                    if (!collect(guard) || !registry.addGuardBreak(guard.registryName().toString(),
                            AnimationAssetRegistry.Evidence.EF_DECLARED, null)) registry.reject();
                } catch (RuntimeException | LinkageError failure) { registry.reject(); }
            }
            var golem = GolemAnimations.GOLEM_NEUTRALIZED;
            if (collect(golem)) registry.addGuardBreak(golem.registryName().toString(),
                    AnimationAssetRegistry.Evidence.EFPI_DECLARED, null);
            else registry.reject();
        } catch (RuntimeException | LinkageError failure) { registry.reject(); complete = false; }

        try {
            var assassinationIds = ExecutionTypeManager.getAssassinationTypeKeys();
            for (var id : assassinationIds) {
                try {
                    collectPair(id.toString(), AnimationAssetRegistry.Action.ASSASSINATION,
                            ExecutionTypeManager.getAssassinationType(id));
                } catch (RuntimeException | LinkageError failure) { registry.reject(); }
            }
            // CE's normal key list also includes assassination keys. Exclude ambiguous overlap
            // rather than relabeling a rear assassination as a normal execution.
            for (var id : ExecutionTypeManager.getExecutionTypeKeys()) {
                if (assassinationIds.contains(id)) continue;
                try {
                    collectPair(id.toString(), AnimationAssetRegistry.Action.EXECUTION,
                            ExecutionTypeManager.getExecutionType(id));
                } catch (RuntimeException | LinkageError failure) { registry.reject(); }
            }
        } catch (RuntimeException | LinkageError failure) { registry.reject(); complete = false; }
        registry.finishInventory(complete);
        // Only the built-in guard and bounded set of known CE native pair types
        // are inspected automatically. Optional addon inventory failures do not
        // invalidate a separately verified stock candidate.
        try {
            nativeActorRig=profile(Armatures.BIPED.get());
            var guard=nativeClip(Animations.BIPED_COMMON_NEUTRALIZED);
            if(guard!=null)nativeCandidates.add(new NativeActionCoverage.Candidate(
                    AnimationAssetRegistry.Action.GUARD_BREAK,guard.id(),null,guard));
            nativeInventoryReady=true;
        } catch(RuntimeException | LinkageError unavailable) { nativeInventoryReady=false; }
    }

    private static void collectPair(String id, AnimationAssetRegistry.Action action, ExecutionTypeManager.Type type) {
        if (type == null || !collect(type.executionAnimation()) || !collect(type.executedAnimation())) {
            registry.reject();
            return;
        }
        var offset = type.offset();
        if (offset == null || !registry.addPair(new AnimationAssetRegistry.Pair(id, action,
                type.executionAnimation().registryName().toString(), type.executedAnimation().registryName().toString(),
                offset.x, offset.y, offset.z, type.rotationOffset(), type.totalTick()))) {
            registry.reject();
            return;
        }
        // Identity, not weapon/Mob names or similarity guesses. This is the
        // CE native default contract for EFPI's existing auto-biped path.
        if(stockPair(action,type) && nativeStockSeen.add(type)){
            var actor=nativeClip(type.executionAnimation());
            var victim=nativeClip(type.executedAnimation());
            if(actor!=null && victim!=null
                    && type.executionAnimation().get().getClass()==ExecutionAttackAnimation.class
                    && type.executedAnimation().get().getClass()==ExecutionHitAnimation.class)
                nativeCandidates.add(new NativeActionCoverage.Candidate(action,id,actor,victim));
        }
    }

    private static boolean stockPair(AnimationAssetRegistry.Action action,ExecutionTypeManager.Type type){
        return switch(action){
            case EXECUTION -> type==ExecutionTypeManager.SWORD_TYPE || type==ExecutionTypeManager.DAGGER_TYPE
                    || type==ExecutionTypeManager.TACHI_TYPE || type==ExecutionTypeManager.SPEAR_TYPE
                    || type==ExecutionTypeManager.GREATSWORD_TYPE || type==ExecutionTypeManager.COLOSSALSWORD_TYPE;
            case ASSASSINATION -> type==ExecutionTypeManager.ASSASSINATION_DAGGER_TYPE
                    || type==ExecutionTypeManager.ASSASSINATION_COLOSSALSWORD_TYPE;
            default -> false;
        };
    }

    private static NativeActionCoverage.Clip nativeClip(AssetAccessor<? extends StaticAnimation> accessor){
        try {
            if(accessor==null||accessor.isEmpty()||accessor.registryName()==null
                    ||AnimationManager.byKey(accessor.registryName().toString())!=accessor)return null;
            var animation=accessor.get();
            if(animation==null||animation.isInvalid()||animation.getArmature()==null
                    ||animation.getArmature().isEmpty())return null;
            var rig=profile(animation.getArmature().get());
            var inspected=EpicFightClipAdapter.inspect(rig.fingerprint(),animation.getAnimationClip());
            if(!inspected.available())return null;
            return new NativeActionCoverage.Clip(accessor.registryName().toString(),rig,inspected.clip().tracks().keySet());
        }catch(RuntimeException | LinkageError unavailable){return null;}
    }

    /** Bounded startup/reload diagnostics, no per-entity logging. */
    public static synchronized String nativeBaselineSummary(){
        return "ready="+nativeInventoryReady+" candidates="+nativeCandidates.stream()
                .map(c->c.action()+":"+c.id()).sorted().toList();
    }

    /** Server-authoritative basic coverage, separate from CE's actual weapon,
     * state, pair resolver and terrain preflight. No animation is reassigned. */
    public static synchronized NativeStatus nativeAutoHumanoidCoverage(LivingEntityPatch<?> patch){
        if(!active||!nativeInventoryReady)return NativeStatus.PENDING;
        try{
            if(!serverPatch(patch))return NativeStatus.PENDING;
            var guard=patch.getHitAnimation(StunType.NEUTRALIZE);
            if(guard==null||guard!=Animations.BIPED_COMMON_NEUTRALIZED||guard.registryName()==null
                    ||AnimationManager.byKey(guard.registryName().toString())!=guard)
                return NativeStatus.GUARD_BREAK_UNAVAILABLE;
            var target=profile(patch.getArmature());
            var key=new NativeKey(target.fingerprint(),guard.registryName().toString());
            var result=nativeCoverage.get(key);
            if(result==null){
                result=NativeActionCoverage.evaluate(target,nativeActorRig,key.guard(),nativeCandidates);
                if(nativeCoverage.size()>=512)nativeCoverage.remove(nativeCoverage.keySet().iterator().next());
                nativeCoverage.put(key,result);
                if(RUNTIME_DIAGNOSTICS&&nativeDecisionLogs<256){
                    nativeDecisionLogs++;
                    org.slf4j.LoggerFactory.getLogger("EFPI Native Animation Coverage").info(
                            "[EFPI-RUNTIME-ELIGIBILITY] generation={} target={} rig={} supported={} selected={} missing={}",
                            generation,patch.getOriginal().getType(),key.skeleton(),result.supported(),
                            result.selected(),result.missing());
                }
            }
            if(result.supported())return NativeStatus.READY;
            for(var action:AnimationAssetRegistry.Action.values()){
                var failure=result.missing().get(action);
                if(failure==null)continue;
                if(failure==NativeActionCoverage.Failure.INCOMPATIBLE_BIND)return NativeStatus.INCOMPATIBLE_BIND;
                return switch(action){
                    case GUARD_BREAK -> NativeStatus.GUARD_BREAK_UNAVAILABLE;
                    case EXECUTION -> NativeStatus.EXECUTION_UNAVAILABLE;
                    case ASSASSINATION -> NativeStatus.ASSASSINATION_UNAVAILABLE;
                };
            }
            return NativeStatus.INCOMPATIBLE_BIND;
        }catch(RuntimeException | LinkageError unavailable){return NativeStatus.PENDING;}
    }

    private static boolean collect(AssetAccessor<? extends StaticAnimation> accessor) {
        if (accessor == null || accessor.isEmpty() || accessor.registryName() == null) return false;
        var animation = accessor.get();
        if (animation == null || animation.isInvalid()) return false;
        var armature = animation.getArmature();
        if (armature == null || armature.isEmpty()) return false;
        var profile = profile(armature.get());
        return registry.addAsset(new AnimationAssetRegistry.Asset(accessor.registryName().toString(),
                profile.fingerprint(), animation.getClass().getName()), profile);
    }

    /** Only the actual adopted native task may call this with its resolved type.
     * Registered clip identity and exact CE behavior are required, not a guessed
     * weapon/Mob classification. A dynamic type is not made reusable here.
     */
    public static synchronized ExecutionVisualBinding nativeVisualBinding(ExecutionTypeManager.Type type){
        if(!active||type==null)return null;
        try{
            var attack=type.executionAnimation();var victim=type.executedAnimation();
            if(attack==null||victim==null||attack.isEmpty()||victim.isEmpty()
                    ||attack.registryName()==null||victim.registryName()==null
                    ||AnimationManager.byKey(attack.registryName().toString())!=attack
                    ||AnimationManager.byKey(victim.registryName().toString())!=victim)return null;
            var a=attack.get();var v=victim.get();
            if(a==null||v==null||a.isInvalid()||v.isInvalid()
                    ||a.getClass()!=ExecutionAttackAnimation.class||v.getClass()!=ExecutionHitAnimation.class)return null;
            String digest=visualDigest(v);
            return digest==null?null:new ExecutionVisualBinding(
                    attack.registryName().toString(),victim.registryName().toString(),digest);
        }catch(RuntimeException|LinkageError unavailable){return null;}
    }

    /** Actor proof uses the same bounded plain clip digest cache as the victim.
     * Null leaves the existing victim-only visual binding intact. */
    public static synchronized String executorVisualDigest(ExecutionTypeManager.Type type){
        if(!active||type==null)return null;
        try{
            var a=type.executionAnimation();
            if(a==null||a.isEmpty()||a.registryName()==null||AnimationManager.byKey(a.registryName().toString())!=a
                    ||a.get().getClass()!=ExecutionAttackAnimation.class)return null;
            return visualDigest(a.get());
        }catch(RuntimeException|LinkageError unavailable){return null;}
    }

    private static String visualDigest(StaticAnimation v){
        if(v==null||v.isInvalid())return null;
        var raw=v.getAnimationClip();var accessor=v.getArmature();
        if(raw==null||accessor==null||accessor.isEmpty()||accessor.get()==null)return null;
        var rig=accessor.get();var known=visualDigests.get(v);
        if(known==null||known.clip()!=raw||known.rig()!=rig){
            String digest=null;
            long keys=0;
            boolean bounded=raw.getJointTransforms().size()<=PoseRetargeter.MAX_TRACKS;
            if(bounded)for(var sheet:raw.getJointTransforms().values()){
                if(sheet==null||sheet.getKeyframes()==null){bounded=false;break;}
                keys+=sheet.getKeyframes().length;
                if(keys>GuardBreakVisualPlan.MAX_KEYS){bounded=false;break;}
            }
            if(bounded){
                var checked=EpicFightClipAdapter.inspect(profile(rig).fingerprint(),raw);
                if(checked.available())digest=AnimationEvidenceDigest.clip(checked.clip());
            }
            known=new VisualDigest(raw,rig,digest);
            if(visualDigests.size()>=128&&!visualDigests.containsKey(v))
                visualDigests.remove(visualDigests.keySet().iterator().next());
            visualDigests.put(v,known);
        }
        return known.digest();
    }

    /** Observe a native patch's distinct neutralize, before EFPI's fallback is installed.
     * A source observation is not a guarantee that the patch author owns its animation.
     * No source entity ID is used as a candidate lookup restriction.
     */
    public static synchronized void observePatch(LivingEntityPatch<?> patch, boolean initialized, String entityId) {
        if (!active || !initialized || patch == null || entityId == null) return;
        try {
            if (patch.getOriginal() == null || patch.getOriginal().level().isClientSide
                    || !observed.add(patch)) return;
            if (patch.getClass().getName().startsWith("dev.nire9734.epicfightposture.")) return;
            var shape = profile(patch.getArmature());
            registry.addSkeleton(shape);
            if (!PostureExecutionEligibility.hasDistinctNeutralize(patch)) return;
            var guard = patch.getHitAnimation(StunType.NEUTRALIZE);
            if (!collect(guard) || !registry.addGuardBreak(guard.registryName().toString(),
                    AnimationAssetRegistry.Evidence.PATCH_OBSERVED,
                    new AnimationAssetRegistry.Source(entityId, patch.getClass().getName(), shape.fingerprint())))
                registry.reject();
        } catch (RuntimeException | LinkageError failure) { registry.reject(); }
    }

    /** Observe only an actual CE resolver return in a player-initiated action.
     * No extra callback invocation, no mutation, and no synthetic registered type ID.
     * Unregistered/ambiguous dynamic types remain observations, never reusable bindings.
     */
    public static synchronized void observeResolvedPair(AnimationAssetRegistry.Action action,
            LivingEntityPatch<?> executor, LivingEntityPatch<?> target, ExecutionTypeManager.Type type) {
        if (!active || type == null || !registry.observationCapacity()) return;
        try {
            if (!serverPatch(executor) || !serverPatch(target)) return;
            var attack = type.executionAnimation();
            var victim = type.executedAnimation();
            if (attack == null || victim == null || attack.isEmpty() || victim.isEmpty()
                    || attack.registryName() == null || victim.registryName() == null) return;
            // Only globally registered accessors can become inventory entries.
            var manager = AnimationManager.getInstance();
            if (manager.byKey(attack.registryName()) != attack || manager.byKey(victim.registryName()) != victim) return;
            var ap = profile(executor.getArmature());
            var vp = profile(target.getArmature());
            var attackArmature = attack.get().getArmature();
            var victimArmature = victim.get().getArmature();
            if (attackArmature == null || attackArmature.isEmpty() || victimArmature == null || victimArmature.isEmpty()
                    || !ap.fingerprint().equals(profile(attackArmature.get()).fingerprint())
                    || !vp.fingerprint().equals(profile(victimArmature.get()).fingerprint())) return;
            var offset = type.offset();
            if (offset == null || !collect(attack) || !collect(victim)) return;
            registry.addObservedPair(new AnimationAssetRegistry.ObservedPair(action, attack.registryName().toString(),
                    victim.registryName().toString(), offset.x, offset.y, offset.z, type.rotationOffset(), type.totalTick(),
                    source(executor,ap), source(target,vp)));
        } catch (RuntimeException | LinkageError failure) { registry.reject(); }
    }

    private static boolean serverPatch(LivingEntityPatch<?> patch) {
        return patch != null && patch.getOriginal() != null && !patch.getOriginal().level().isClientSide;
    }
    private static AnimationAssetRegistry.Source source(LivingEntityPatch<?> patch, SkeletonProfile shape) {
        return new AnimationAssetRegistry.Source(BuiltInRegistries.ENTITY_TYPE.getKey(patch.getOriginal().getType()).toString(),
                patch.getClass().getName(), shape.fingerprint());
    }

    /** Explicit on-demand discovery, not called by gameplay yet. No eligibility or playback change. */
    public static synchronized Optional<AnimationCandidateIndex.Search> discover(LivingEntityPatch<?> target,
            LivingEntityPatch<?> executor) {
        if (!active) return Optional.empty();
        try {
            if (!serverPatch(target) || (executor != null && !serverPatch(executor))) return Optional.empty();
            var shape = profile(target.getArmature());
            var attacker = executor == null ? null : profile(executor.getArmature());
            long revision = registry.revision();
            if (candidateIndex == null || indexRevision != revision) {
                candidateIndex = new AnimationCandidateIndex(registry.snapshot(), RuntimeAnimationRegistry::readClip);
                indexRevision = revision;
            }
            return Optional.of(candidateIndex.search(shape, attacker, source(target,shape)));
        } catch (RuntimeException | LinkageError failure) { return Optional.empty(); }
    }

    /** Operator-only diagnostic: actual server bind/roles and bounded conversion evidence.
     * No inferred model hashes, catalogue installation, gameplay or eligibility changes. */
    public static synchronized List<String> audit(LivingEntityPatch<?> target,LivingEntityPatch<?> executor) {
        if(!active||!serverPatch(target)||!serverPatch(executor))return List.of("server inventory or patches unavailable");
        try {
            var t=profile(target.getArmature());var a=profile(executor.getArmature());
            var search=discover(target,executor).orElse(null);
            if(search==null)return List.of("server candidate discovery unavailable");
            long revision=registry.revision();
            if(digestRevision!=revision){clipDigests.clear();digestRevision=revision;}
            List<String> lines=new ArrayList<>();
            lines.add("target="+source(target,t)+" executor="+source(executor,a));
            try {
            var neutralize=target.getHitAnimation(StunType.NEUTRALIZE);
            var player=target.getAnimator()==null?null:target.getAnimator().getPlayerFor(null);
            var real=player==null||player.isEmpty()?null:player.getRealAnimation();
            lines.add("nativeNeutralize="+(neutralize==null?"none":neutralize.registryName())
                    +" distinct="+PostureExecutionEligibility.hasDistinctNeutralize(target)
                    +" realAnimation="+(real==null?"none":real.registryName())
                    +" guardPlaying="+PostureExecutionEligibility.isGuardBreakPlaying(target)
                    +" executionVictimPlaying="+PostureExecutionEligibility.isExecutionVictimAnimationActive(target));
            }catch(RuntimeException|LinkageError failure){lines.add("native playback probe unavailable");}
            lines.add("generation="+search.generation()+" revision="+search.revision()+" complete="+search.inventoryComplete()
                    +" filtered="+search.structurallyFiltered()+" preliminaryAllThree="+search.allThreePreliminary());
            var context=new AnimationEligibility.Context(source(target,t),source(executor,a),null,null,null,
                    AnimationEligibility.Policy.PRESERVE_NATIVE);
            var verdict=AnimationEligibility.evaluate(new AnimationEligibility.Stamp(generation,registry.revision()),
                    context,new AnimationEligibility.Catalogue(0,Map.of()),search,RuntimeAnimationRegistry::clipDigest);
            lines.add("newEligibility="+verdict.outcome()+" (full reviewed catalogue unavailable; separate from native baseline)");
            var stockGuard=Animations.BIPED_COMMON_NEUTRALIZED;
            var nativeDecision=stockGuard==null||stockGuard.registryName()==null?null:
                    nativeCoverage.get(new NativeKey(t.fingerprint(),stockGuard.registryName().toString()));
            if(nativeDecision!=null)lines.add("nativeAutoHumanoidCached selected="+nativeDecision.selected()
                    +" missing="+nativeDecision.missing());
            for(var action:AnimationAssetRegistry.Action.values()){
                var candidates=search.byAction().getOrDefault(action,List.of());
                lines.add(action+" candidates="+candidates.size()+" preliminary="+search.candidates(action).size());
                // At most one conversion per action. List the best three, including rejection reasons.
                for(var c:candidates.stream().limit(3).toList()){
                    String pair=c.registeredPair()!=null?c.registeredPair().typeId():
                            c.observedPair()!=null?"observed-only":"none";
                    lines.add(action+" choice="+AnimationEligibility.Choice.of(c).digest()+" victim="+c.victim().id()
                            +" attacker="+(c.attacker()==null?"none":c.attacker().id())+" pair="+pair
                            +" status="+c.status()+" native="+c.nativeHint()+" reason="+c.reason());
                }
                var best=search.candidates(action).stream().findFirst().orElse(null);
                if(best==null)continue;
                String raw=clipDigest(best.victim());
                String attacker=best.attacker()==null?null:clipDigest(best.attacker());
                String conversion="not required";
                if(best.status()==AnimationCandidateIndex.Status.RETARGET_REQUIRED){
                    var result=previewRetarget(search,best);
                    conversion=result.previewReady()?"PREVIEW_READY "+AnimationEvidenceDigest.clip(result.clip()):
                            result.status()+" "+result.reason();
                }
                lines.add(action+" bestSourceClip="+raw+" attackerClip="+attacker+" conversion="+conversion);
            }
            return List.copyOf(lines);
        }catch(RuntimeException|LinkageError failure){return List.of("audit unavailable: "+failure.getClass().getSimpleName());}
    }

    /** Explicit shadow assessment using server-owned, reviewed model descriptors
     * and catalogue. No client claims, legacy eligibility or tick-path changes. */
    public static synchronized Optional<AnimationEligibility.Result> assess(
            LivingEntityPatch<?> target,LivingEntityPatch<?> executor,
            AnimationEligibility.Context context,AnimationEligibility.Catalogue catalogue) {
        if(!active||context==null||catalogue==null)return Optional.empty();
        try {
            if(!serverPatch(target)||!serverPatch(executor))return Optional.empty();
            var t=profile(target.getArmature());var a=profile(executor.getArmature());
            if(!source(target,t).equals(context.target())||!source(executor,a).equals(context.executor()))return Optional.empty();
            long revision=registry.revision();
            if(digestRevision!=revision){clipDigests.clear();digestRevision=revision;}
            return Optional.of(eligibilityCache.get(new AnimationEligibility.Stamp(generation,revision),context,catalogue,
                    ()->discover(target,executor).orElse(null),RuntimeAnimationRegistry::clipDigest));
        }catch(RuntimeException|LinkageError failure){return Optional.empty();}
    }
    public static synchronized AnimationEligibilityCache.Stats eligibilityStats(){return eligibilityCache.stats();}
    private static String clipDigest(AnimationAssetRegistry.Asset asset){
        var known=clipDigests.get(asset);if(known!=null)return known.orElse(null);
        String digest=null;
        try{
            var accessor=AnimationManager.getInstance().byKey(asset.id());
            if(accessor!=null&&!accessor.isEmpty()&&accessor.registryName()!=null&&accessor.registryName().toString().equals(asset.id())){
                var animation=accessor.get();
                if(animation!=null&&!animation.isInvalid()&&animation.getArmature()!=null&&!animation.getArmature().isEmpty()
                        &&profile(animation.getArmature().get()).fingerprint().equals(asset.skeleton())
                        &&animation.getClass().getName().equals(asset.animationClass())){
                    var inspected=EpicFightClipAdapter.inspect(asset.skeleton(),animation.getAnimationClip());
                    if(inspected.available())digest=AnimationEvidenceDigest.clip(inspected.clip());
                }
            }
        }catch(RuntimeException|LinkageError failure){/* unsupported clip */}
        if(digest!=null)clipDigests.put(asset,Optional.of(digest));
        if(clipDigests.size()>2048)clipDigests.remove(clipDigests.keySet().iterator().next());
        return digest;
    }

    /** Explicit detached victim-clip preview. Neither discovery nor this API enables posture or playback. */
    public static synchronized PoseRetargeter.Result previewRetarget(AnimationCandidateIndex.Search search,
            AnimationCandidateIndex.Candidate candidate) {
        if (!active || search == null || candidate == null || search.generation() != generation
                || search.revision() != registry.revision()
                || !search.byAction().getOrDefault(candidate.action(), List.of()).contains(candidate))
            return PoseRetargeter.failure(PoseRetargeter.Status.STALE_CANDIDATE, "inventory changed or candidate absent");
        var plan = candidate.dimensionPlan();
        if (candidate.status() != AnimationCandidateIndex.Status.RETARGET_REQUIRED || plan == null
                || !plan.targetFingerprint().equals(search.targetSkeleton()))
            return PoseRetargeter.failure(PoseRetargeter.Status.INVALID_CLIP, "candidate has no applicable preview plan");
        try {
            var asset = candidate.victim();
            var accessor = AnimationManager.getInstance().byKey(asset.id());
            if (accessor == null || accessor.isEmpty() || accessor.registryName() == null
                    || !accessor.registryName().toString().equals(asset.id()))
                return PoseRetargeter.failure(PoseRetargeter.Status.INVALID_CLIP, "animation not registered");
            var animation = accessor.get();
            if (animation == null || animation.isInvalid() || animation.getArmature() == null
                    || animation.getArmature().isEmpty()
                    || !profile(animation.getArmature().get()).fingerprint().equals(asset.skeleton())
                    || !animation.getClass().getName().equals(asset.animationClass()))
                return PoseRetargeter.failure(PoseRetargeter.Status.INVALID_CLIP, "asset changed or incompatible");
            return EpicFightClipAdapter.convert(plan, asset.skeleton(), animation.getAnimationClip());
        } catch (RuntimeException | LinkageError failure) {
            return PoseRetargeter.failure(PoseRetargeter.Status.INVALID_CLIP, "asset preview unavailable");
        }
    }

    private static ClipRequirements readClip(AnimationAssetRegistry.Asset asset) {
        var accessor = AnimationManager.getInstance().byKey(asset.id());
        if (accessor == null || accessor.isEmpty() || accessor.registryName() == null
                || !accessor.registryName().toString().equals(asset.id()))
            return ClipRequirements.unavailable("animation not registered");
        var animation = accessor.get();
        if (animation == null || animation.isInvalid() || animation.getArmature() == null
                || animation.getArmature().isEmpty()
                || !profile(animation.getArmature().get()).fingerprint().equals(asset.skeleton())
                || !animation.getClass().getName().equals(asset.animationClass()))
            return ClipRequirements.invalid("asset changed or incompatible");
        // EF may lazily load here. Only shortlisted clips, only explicit server discovery.
        var clip = animation.getAnimationClip();
        if (clip == null || clip.getJointTransforms().isEmpty())
            return ClipRequirements.unavailable("no inspectable clip tracks");
        double duration = clip.getClipTime();
        if (!Double.isFinite(duration) || duration <= 0)
            return ClipRequirements.invalid("invalid clip duration");
        if (clip.getJointTransforms().size() > 512) return ClipRequirements.unavailable("track inspection budget exceeded");
        long frameCount = 0;
        for (var entry : clip.getJointTransforms().entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank() || entry.getValue() == null)
                return ClipRequirements.invalid("invalid track");
            var frames = entry.getValue().getKeyframes();
            if (frames == null || frames.length == 0) return ClipRequirements.invalid("empty track");
            frameCount += frames.length;
            if (frameCount > 200_000) return ClipRequirements.unavailable("keyframe inspection budget exceeded");
            float previous = -Float.MAX_VALUE;
            for (var frame : frames) {
                if (frame == null || frame.transform() == null || !Float.isFinite(frame.time()) || frame.time() < previous)
                    return ClipRequirements.invalid("invalid keyframe times");
                previous = frame.time();
            }
        }
        return ClipRequirements.available(clip.getJointTransforms().keySet(), duration);
    }

    private static SkeletonProfile profile(Armature armature) {
        if (armature == null) throw new IllegalArgumentException("missing armature");
        var cached = skeletonCache.get(armature);
        if (cached != null) return cached;
        var result = EpicFightSkeletonReader.inspect(armature);
        skeletonCache.put(armature, result);
        return result;
    }
}
