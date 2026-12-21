# EFPI 3.5.0 / RETARGET.1 — binding plan and dimension compensation

Baseline MATCH.2: 041b50fdbbc05c24e28b540a61fca1c11a6dfd0a.
CI 50750941603: Forge 1.20.1, NeoForge 1.21.1, Windows bootstrap succeeded.

## Scope and reuse

Existing HumanoidArmatureFactory builds target-proportioned canonical BIPED
bind transforms; HumanoidSkinWeightResolver and SecondaryDeformationPolicy
handle mesh deformation. These continue unchanged. This stage handles
already extracted arbitrary Epic Fight skeletons, not mesh reconstruction.
Reuses MATCH.1's correspondence, bind-local/world basis and segment geometry,
and the existing immutable SkeletonVec3. No new optional mod dependency.
Neither source nor target skeleton is replaced, no original clip is mutated,
no animation is played and no Posture/AI/network/placement behavior changes.

## Directional plan

RetargetPlan.prepare(source,target) recomputes the MATCH.1 assessment and
requires its unambiguous full parent-preserving source embedding. Fingerprints,
source and target names/IDs and parent edges are preserved. Target-only joints
are recorded and remain untouched. Renamed structural correspondence is
explicitly marked for semantic review; a structural map is not anatomical
proof. Missing source joints, ambiguity, collapsed segments or invalid geometry
produce no plan. No numeric joint ID or entity ID is used as matching evidence.

For non-root joint j, measure the source and target incoming edge in model
bind space. The compensation ratio is targetLength/sourceLength for that
particular segment, not a global height ratio. Uniform scaling of bind bases
is supported, but the proper-basis test rejects reflected, nonuniform
or sheared mapped bind matrices (relative axis length/orthogonality tolerance
0.002). This is a deliberately conservative initial policy: real nonuniform
binds need an adapter rather than a guessed quaternion. Segment ratios must
be in [0.125,8] and within a factor 4 of the median measured ratio. These are
provisional numerical guardrails, not permanently certified anatomical limits.

For a bind-relative local translation delta d_s, the preliminary dimension
conversion is:

    d_t = inverse(B_t) * B_s * d_s * (L_t / L_s)

B_s/B_t are accumulated source/target bind-space bases (without their
translation). This preserves the bind-space displacement direction, scales
by the specific incoming segment, and avoids double-scaling if target bind
axes already carry uniform scale. The inverse uses the actual basis inverse,
not a transpose assumption. Zero remains zero, the target's bind pivot is
never overwritten, and no absolute coordinate is treated as a delta. This
is not the full semantic rotation retarget: rest-pose differences, joint
rotation/scale, animated parent bases, constraints and quaternion continuity
remain RETARGET.2. Root translation is explicitly deferred to root-motion,
contact and pair analysis; median scale is only a hint. Both-zero helper
segments permit a zero translation only, not guessed displacement. Track
preview is all-or-nothing and retains ordered original key times; if root,
helper, unknown joint or invalid delta prevents conversion it returns no partial
track. This is a translation-only preview API, not an EF AnimationClip
replacement. It is not wired to live keyframes/playback yet.

## Candidate connection

AnimationCandidateIndex builds one plan per shortlisted source/target skeleton
pair per discovery query, reused by every guard or execution/assassination
candidate with that fingerprint. Non-exact candidates require a valid plan
and source track mapping; otherwise RETARGET_PLAN_DEFERRED or MISSING_TRACKS.
TrackCoverage records root/helper tracks explicitly as deferred and marks
missing tracks. Exact bind candidates bypass dimension conversion, not the
existing clip/attacker checks. Existing dynamic pair observations remain
OBSERVATION_ONLY (or another deferred reason). A plan-ready candidate remains
RETARGET_REQUIRED and is not an eligibility decision.

## Data and verification

Both supplied EF JARs (20.15.4 Forge and 21.17.3.1 NeoForge) were inspected:
real bind JSON matrices use row-major storage converted by EF to OpenMatrix4f
field order (m30/m31/m32 translation). In both versions Biped's right thigh
incoming edge is about 0.1250 units vs Enderman 0.1393 (~1.114x), whereas
right hand's incoming edge is about 0.3000 vs 0.8803 (~2.934x) before parent
transforms; these are joint intervals, not rendered limb lengths or animation
motion. The fixture reads installed EF assets and does not copy them. The
raw fixture does not invoke EF's live loader/root coordinate conversion.
Tests cover independent proportions, bind-space basis and scale, source/target
immutability, root/helper deferral, unknown tracks, ambiguous/missing source,
reflection/shear/nonuniform/collapsed/extreme bind, renamed correspondence,
candidate plan reuse, translation-track time continuity and real EF
Biped -> Enderman dimensions. Local Java compiler/Gradle unavailable;
CI compiles/tests on both loaders. No in-game naturalness claim yet.

## Follow-up

RETARGET.2: validate EF pose/track transform convention including matrix and
attribute formats, derive and apply rotation/scale channels with rest/axis
conversion, preserve key-time and quaternion continuity, handle limits and
unsupported channels with diagnostics; generate immutable converted clip
data before any playback integration. Root movement, support contacts,
player/victim matching and terrain remain distinct downstream work.
ELIGIBILITY.1 must not enable any 3-role candidate until the actual
conversion and safe playback contract are verified.
