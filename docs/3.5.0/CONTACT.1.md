# EFPI 3.5.0 / CONTACT.1 — support geometry and contact evidence

Baseline RETARGET.2: 6cd5de99f57f627e488a5f1353d5f768ff76d78b.
CI 50755802322: Forge 1.20.1 / NeoForge 1.21.1 / Windows bootstrap all succeeded.

## Scope

Read-only model-space diagnostic analysis. No entity movement, floor locks,
IK, animation mutation, gameplay eligibility, AI, networking, or server
world queries. Neither the server's entity AABB nor joint pivot is treated
as a mesh contact surface. Existing optional add-on behavior is unchanged.
EF/CE remain the only required Mod dependencies. Actual mesh capture and
delivery in dedicated-server multiplayer, trusted animation phase metadata,
player/target relative placement and live root motion are downstream work.

## Geometry and pose

Both supplied EF versions (20.15.4 Forge and 21.17.3.1 NeoForge) expose
the plain bind-relative clip format and use linear translation/scale
and normalized/sign-adjusted quaternion interpolation. Joint transforms
compose parent * localBind * T * R_EF * S for plain channels. ContactPoseSampler
uses this convention with every ancestor and INCLUDES the root bind
translation (unlike MATCH's root-independent dimensions). Missing animated
tracks retain bind transforms. Unknown tracks, invalid geometry, incomplete
track ranges, invalid/extreme scale and unsupported clip data fail closed.
A singleton key at zero is a constant preview. No blend/pose modifiers,
external entity motion, shader or dynamic animation behavior is simulated.
Native composition/interpolation comparison test checks matrix elements.

Surface input supplies a skeleton fingerprint, bind-model positions,
skin influence names/weights, region IDs and provenance. A point's
per-joint bind-local position is precomputed using inverse world bind
(including scale and translation). Each sample evaluates the weighted
sum of animated joint transforms of those local positions, not simply the
joint origin. This is standard linear skinning for plain model geometry.
Multiple points per region and multiple limbs are supported; no humanoid
constraint. Explicit region metadata can identify soles, knees, hands,
back, torso, or other structures. A generic grouping by dominant skin
joint is available for actual surface vertices; it describes geometry,
not anatomical meaning. JOINT_PROXY data can produce clearance diagnostic
values but cannot yield support intervals. Surface provider must identify
actual body vertices; visible mesh variants, accessories, hidden geometry
and full coverage are not certified by this API.

## Sampling and intent

Caller supplies a plane (unit normal and offset) and tolerances in model
units/seconds, sample frequency 10–120 Hz, and minimum contact duration.
No inferred ground from the minimum moving point, no implicit Y-up,
no inferred ground intent from being close to a floor. Raw EF mesh fixture
uses Z-up; runtime coordinate transforms must use consistent axes.
Grid includes uniform time steps, original key times (near duplicate
times merged within 1e-5 s), and phase boundaries. Source and transformed
clips preserve identical times. Max 4096 samples, 128 regions, 4096
points, 8 influences per point, 4 million sample*(bones+influences)
work units, plus the existing clip caps. Reject unsupported workloads
rather than silently skipping required geometry. All analysis is explicit,
not a gameplay tick task or an eligibility test.

An explicit phase window is one of GROUND_ALLOWED, AIRBORNE, CARRIED,
UNKNOWN; unspecified times are UNKNOWN. Only GROUND_ALLOWED with mesh
surface evidence can produce stationary/sliding support observations.
AIRBORNE/CARRIED are excluded even with low vertex height. Unknown intent
does not produce support intervals. Plane clearance/penetration can still
be reported, without implied correction. A point must be within height
tolerance at BOTH adjacent samples and have sufficiently low normal
speed; tangential displacement uses the SAME material point, never
difference between changing lowest vertices. A stationary contact is
preferred if one candidate point is stable; otherwise report sliding
when a near-ground point moves too quickly. Report transition/clear
otherwise. Signed lowest height at both endpoints, lowest point positions,
contact point ID and positions, speed (-1 when unavailable), and
penetration are exposed for diagnostics. Penetrating segments are excluded
from support intervals. Consecutive region-level states exceeding minimum
duration form intervals; region continuity is NOT a fixed point lock.
No continuous collision guarantee or center-of-mass/force certification.

Comparison explicitly maps source and target regions, requires identical
sampling grid/settings and actual mesh evidence, and checks target
clearance, penetration, sliding or unresolved contact during source
stationary support intervals. Source penetrating/unknown/airborne phases
are not correction references. Different mesh vertex lists are supported;
semantic region correspondence must be established externally. Results are
not a correction authorization. This is independent of terrain safety
and does not invalidate basic eligibility on a particular ledge.

## EF bridge and verification

EpicFightClipAdapter.inspect now exposes the same validated detached
plain source data used by convert; auxiliary entries, malformed keys and
unknown types still fail closed. No automatic contact call was added to
the runtime registry.

Raw mesh JSON from installed EF JARs supplies positions, vcounts,
weights, vindices and armature joint IDs. Both JARs contain 260 Biped
vertices, 138 Enderman, 88 Spider and 520 Dragon. Counts/weights/influence
indices were checked directly in each JAR. Test-only fixture reads these
assets at runtime, without vendoring, and compares Biped guard_break1
(20 tracks, 154 keys, 2s) against the converted Enderman clip, including
surface geometry. No authoritative phase windows are supplied for this
asset yet; it must yield zero confirmed support intervals (not a claim
that the animation has no real contacts). A native EF FK comparison and
Spider/Dragon inventory tests are also included for both loader CI.

Local pure implementation compiled with Java 17 source/target options
using the installed JDK 21 compiler. Six synthetic tests executed with
a local assertion shim: weighted skinning and root bind translation;
foot to back/hand transfer; phase and proxy exclusions; stationary source
vs slide/float/penetration target; changing lowest vertex and penetration rejection; eight limbs, malformed inputs
and budget rejection. Independent raw fixture smoke using SciPy decomposition
and the Java analyzer: Biped 1965 and Enderman 2096 region-sample segments,
zero support intervals with unknown intent; timelines comparable.
This is not native EF execution or in-game naturalness verification.
Native tests and complete Gradle builds require CI.

## CONTACT.1 CI correction

Run 50758228265 failed one native FK assertion on each loader (Forge line
100, 545/546 passed; NeoForge 519/520 passed). Windows bootstrap passed.
Disassembly of OpenMatrix4f.fromQuaternion in EF 20.15.4 and 21.17.3.1
confirms m01 = 2(xy-zw), m10 = 2(xy+zw), with mXY column-major.
Therefore R_EF(q) = R_conventional(q)^T. The initial sampler incorrectly
used the conventional active rotation directly. Fix at the FK boundary
only by inverting the interpolated quaternion before creating basis
columns. Raw clip components, retargeted clips, interpolation and global
SkeletonQuat operations remain unchanged. A basis-change conjugation
C*q*C^-1 remains valid under the transpose convention for orthogonal C.
The original raw smoke established data flow, not EF rotation equivalence.
Retain the failed native comparison unchanged and add an independent
asymmetric 90-degree rotation and scaled child/mesh test (180 degrees alone
could not detect this sign error). The new test failed against the old\nsampler and passed after the fix; all seven synthetic CONTACT.1 tests\npassed locally with the assertion shim. No tolerance relaxation or test removal.\nNative parity still requires the new loader CI.

## Next

CONTACT.2 must derive grounded corrections only from verified source
contact/phase and target surface evidence with limits, contact continuity,
and explicit root-motion/airborne/carry handling. Point stability,
cumulative slide, floor penetration, geometry completeness and correction
quality require verification before Foot Lock/IK or playback integration.
PAIR.1 must reconcile player and victim contacts and movement. CACHE.1
must include actual surface/model geometry identity, animation/phase
revision and analysis settings; skeleton fingerprint alone cannot
distinguish mesh variants. ELIGIBILITY.1 remains gated on verified three
actions and safe playback. No newly supported Mob is enabled here.
