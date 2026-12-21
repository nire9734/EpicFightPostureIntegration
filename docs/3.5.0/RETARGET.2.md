# EFPI 3.5.0 / RETARGET.2 — immutable TRS clip preview

Baseline RETARGET.1: 121172e1b02ea5cccc23ec0ac4bfcf0d032d6667.
CI 50753233746: Forge 1.20.1, NeoForge 1.21.1 and Windows bootstrap succeeded.

## Actual dependency contract

Inspected the supplied EF 20.15.4 Forge and EF 21.17.3.1 NeoForge JARs.
Both use JointTransform translation/Quaternionf/scale and AnimationClip's
named TransformSheet/Keyframe arrays. The matrix JSON loader transposes
row-major data, applies the root coordinate conversion when appropriate,
and multiplies by inverse joint-local bind before decomposition. The
attribute-format path constructs bind-relative TRS channels directly.
The runtime conversion takes the already loaded clip, never guesses its
JSON format or repeats the loader's root conversion. JointTransform.toMatrix
uses T*R*S. Auxiliary transform entries affect composition; both inspected
versions have a private entries map and no public reader for emptiness.
The adapter caches a read-only reflective field probe and rejects any
nonempty map, failed probe, subclass or unsupported channel. It does not
copy/mutate unknown auxiliary transforms. This boundary must be reverified
on EF updates. No additional required Mod.

## Conversion

Reuse RETARGET.1's directional plan and inverse accumulated bind-basis
translation compensation. For rotation extract a proper orthonormal frame
from each accumulated bind basis (small export rounding tolerated). Let
C = inverse(Q_target) * Q_source; transform local rotation q to C*q*inverse(C).
This preserves the rotation angle in the common bind model frame, not
necessarily its anatomical intent on differently posed bodies. Align
quaternion signs between adjacent keys; do not resample or change timestamps.
For scale compute C*diag(s)*transpose(C); use the diagonal if residual shear
is within 0.002 relative to maximum scale, otherwise reject the entire clip.
Report any material approximate projection (relative residual above 1e-6).
Nonpositive or extreme scales outside [0.125,8] are unsupported; these
provisional numerical bounds are not anatomical constraints.

Root displacement is basis-converted without anatomical scaling for preview
only. Root-motion review remains mandatory, including movement outside the
clip. Zero-only helper translation rule remains; no arbitrary values are
invented for missing or extra joints. Preserve the input clip and bind poses.
Reject invalid time order/range, quaternion, track, geometry and excessive
data (512 tracks / 200,000 keys). Return no partial converted clip.
All successful results explicitly require joint-limit, root-motion,
contact/pair and playback/event review. Renamed correspondence and bind-axis
differences receive additional review flags. Anatomical joint ranges,
rest-pose adaptation beyond the shared-frame mapping, and dynamic parent
constraints are not certified or clamped blindly.

## Runtime boundary

RuntimeAnimationRegistry.previewRetarget(search,candidate) is explicit,
on-demand, and checks inventory generation/revision, candidate membership
and animation identity, class and bind fingerprint before reading the clip.
It does not change ranking, eligibility, entity state, AI, registration,
animation accessors, event timelines or gameplay. The converted detached
AnimationClip can be materialized for diagnostics, not installed as a live
StaticAnimation. No automatic tick processing and no persistent converted
clip cache yet. CE player-side animation and damage/sound/particle/camera
events are untouched; pair conversion and event alignment are unverified.
An asset's presence and a successful preview are not permission to play it.

## Validation

Added pure tests of basis conjugation, root translation, segment sizing,
nonuniform scale axis permutation, quaternion sign continuity, timing,
immutability, invalid inputs, all-or-nothing rejection. Added native bridge
tests of detached clip construction and auxiliary entry rejection, and a
raw installed EF guard_break1 matrix fixture to Enderman (20 tracks,
154 keys, 2 seconds in both supplied versions). No asset is copied into
EFPI. The raw fixture uses the shared raw bind basis, not a live EF loader
or game playback. The local JDK compiler compiled the pure implementation;
both synthetic tests ran with a local assertion shim. A separate numerical
raw fixture smoke using SciPy decomposition and the Java converter produced
20 tracks and 154 keys. This is not verification of the EF native bridge.
Full Gradle and native bridge tests require both loader CI environments.
No real-time naturalness or dedicated-server playback claim.

## Next

CONTACT.1: support/contact extraction over source and converted poses;
distinguish grounded, airborne and carried phases. CONTACT.2 and PAIR.1:
correction and paired contact/trajectory coherence, including actual
anatomical limits. Eligibility must require independently validated
guard-break, normal execution and rear assassination, plus usable
playback contracts; runtime terrain and direction remain separate.
No newly discovered or transformed Mob becomes eligible at this stage.
