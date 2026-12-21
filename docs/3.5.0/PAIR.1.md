# PAIR.1 — detached paired-motion preview

Baseline: CONTACT.2, 891d82be341e9b82ebbf8cf0f29bcec96382c367.
CI run 50785037267: Forge, NeoForge, Windows successful.

## Provider inspection

Inspected the supplied Combat Evolution 2.3.8.1 Forge 1.20.1 and
2.3.8 NeoForge 1.21.1 binaries. Both construct ExecutionTask with
Type.totalTick(), establish placement and patch yaw in onStart(), and call
playAnimationSynchronized for executionAnimation and executedAnimation
with zero transition argument. onTick() is empty. The task duration is
not proof of either clip's duration, damage-event time, model-space
root motion, world displacement, or blend behavior. No CE asset bytes
are copied into EFPI. No new mandatory dependencies.

## Contract and algorithm

PairMotionPlanner consumes a registered Pair, source and target actor
clips, explicit provider clock/trajectory knots for each actor (shared
pair frame, +Y up), explicit semantic contact anchors and damage-event
schedule. The source asset IDs and source skeleton fingerprints must
match the registry. The source/target actor clocks, IDs, clip durations
and yaw schedules must agree. The CE lifetime is covered separately;
a terminal hold, rate or nonzero start time must be supplied explicitly,
not derived from totalTick. Evidence is a caller-provided provenance
description, not a cryptographic or runtime certification. Provider
integration must verify the actual assets and metadata.

Joint-local anchors allow equipment/hand offsets. Skinned material
anchors use bind inverse and weighted FK, with no entity-name or limb
count assumptions. Both actors can consume an optional CONTACT.2
overlay bound to their exact clip. Source and target anchors are mapped
explicitly; a semantic grip cannot be inferred from a joint name.
References with excessive gap, absent events, unmatched impact markers,
unknown joints or incompatible timing are rejected.

Sampling includes the regular grid, trajectory knots, clip key times,
contact-overlay nodes and exact contact boundaries/damage times.
For each sampled contact, compare the target pair separation vector
to the original pair separation vector in the shared frame. Preserve
small reference residual rather than silently redefining the source pose.
The candidate is the mean horizontal relative offset, split between
actors according to an explicit placement policy, with individual shift
limits. If the original residual is already acceptable no shift is
introduced. Constant offsets preserve the sampled support heights and
do not introduce intra-clip slipping on the model plane. Every sampled
contact must pass the residual tolerance; conflicting or vertical
mismatches and over-budget solutions are refused. This conservative
solver need not find every feasible solution. It neither changes
animation keys nor retimes, rotates or changes the damage schedule.

Successful results expose both actor entity/model origin trajectories
and FK root trajectories separately, the constant offsets, sampled
before/after contact errors and unchanged event markers. All are in
the shared pair frame, not Minecraft world coordinates. The distinction
is required for TERRAIN.1/2; do not assume a visual FK root is an AABB
trajectory. Work/sample/contact budgets constrain preview execution.
No per-tick work or changes to existing runtime eligibility.

## Scope and remaining work

This is a preview of **registered** CE pairs only. Observed native pairs
without stable registered identifiers remain native; generic provider
metadata needs a verified extension path before reuse. A source/target
clip identity string is not a proof of exact registered animation bytes.
Time mapping, anchor/event provenance, support surface/phase evidence and
model-to-world transforms must be supplied/verified by future adapters.
The support overlay retains CONTACT.2's own clip-bound evidence limits.
No unverified asset is enabled, including Enderman/Vex or nonhumanoids.

No dynamic pair IK, vertical correction, yaw adjustment, weapon sweep,
continuous collision, pair mesh collision, terrain validation or live
event interception yet. Inputs for these require verified provider
metadata and runtime testing. Static placement alone cannot resolve
all small/large actor differences. Do not use PREVIEW_READY as a safe
playback or eligibility certificate.

TERRAIN.1 should use actual world collision, support and fluid checks for
the two entity trajectories including start/end, with conservative swept
bounds; unknown curves must fail closed for new automatic playback.
TERRAIN.2 may search bounded safe initial alignments. YAW.1/2 and SYNC.1
remain necessary before live use; existing 3.4.1 behavior stays unchanged.

## Verification

Nine loader-neutral synthetic JUnit cases: split correction and unchanged
event time, vertical refusal, time-varying contact conflict, missing
event/changed clock, unregistered pair/reference gap/placement budget,
weighted mesh anchor/no unnecessary shift, explicit clock/yaw check,
off-grid authored key, shared-frame yaw rotation.
Locally compiled using Java 17 source/target and performed all nine with
a minimal assertion runner; full Gradle/loader CI and in-game animation
quality are separate verification gates.
