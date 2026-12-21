# TERRAIN.2a–d — bounded candidate search and common path warping

Baseline TERRAIN.1: ce0c4841c532fa094cd1406b1dba290ab4e285b8.
Formal CI 50832381075, Forge/NeoForge/Windows successful.

Goal: minimize unnecessary refusal while keeping terrain, pair contact,
support, event timing, ownership and existing 3.4.1 safeguards.
No runtime eligibility changes or native patch overrides.

## 2a: rigid candidates

PairTerrainSearch accepts a prequalified original physical pair trace,
current positions, reviewed alternative plans and bounded search policy.
It tries original first, small translations, common yaw rotations about
the victim's planned start, and a limited set of translation/rotation
combinations. Both actors are transformed in the same coordinate system,
not independently moved apart. Placement travel is bounded separately
per actor; the real pre-placement position is included in a conservative
grounded swept corridor. A separate planning-only placement slot does
not change the actual animation timeline. Candidate body envelope
includes original and rotated bounds; terrain sweep subdivisions tighten
diagonal AABB hulls without skipping any continuous span. Max shift,
yaw and travel are policy choices, not overrides of native CE constraints.
The reviewer must preserve CE/native custom position and facing policies,
including assassination rear geometry.

## 2b: common path warping

A union grid of both actor timelines preserves original knots and
phase boundaries. For shortening, add the same horizontal displacement
to both actors: (compression - 1) * (pair centroid(t) - initial centroid).
For bending, add a bounded piecewise-linear tent sideways in the
declared reference yaw frame, zero at beginning/end. The offsets are
linear within each merged span; no independent actor scaling or yaw
rewriting. Retain source phase and conservative deviation envelopes,
individual clip clock and existing event schedule. Bound offset magnitude
and speed. These are candidate origin trajectories, not modified EF
animation clips or validated foot/weapon transforms.

## 2c: contact and support review gate

Every terrain-pass candidate must pass an explicit reviewer for the
exact candidate, including original and alternatives. This is where
PAIR.1 contact, CONTACT.2 support locks, actor/model transforms,
provider root motion, events and CE placement eligibility must be
validated. Missing/rejected/exceptional review fails closed.
MinecraftTerrainProbe.searchCurrent supplies fresh server probes and
checks actual origins/current body envelopes prior to review.
No actual provider reviewer or live root-motion/IK application yet:
a common translation preserves pair separation, but a planted foot
could still slide, so search success cannot be treated as playback
authorization. Real contact/IK integration and exact motion provenance
remain required before enabling unverified paths.

## 2d: alternate plans

Only separately supplied, prequalified complete pairs of the same
action, distinct stable IDs; their own independent event sequences
stay intact. No asset-by-asset mixing or automatic assumption that any
registry candidate is safe. Reserve part of the candidate budget for
alternatives, baseline choices round-robin followed by a bounded rigid
subset. The proposed alternatives remain subject to terrain and pair
review. This deliberately finite heuristic cannot guarantee finding
every geometrically safe alignment; no forced teleport/floating.

Global caps: 128 candidate attempts, 32768 world queries, 262144
queried cells across candidates, 4096 trace knots, per-candidate probe
and terrain budgets. Search is pre-start only, no per-tick analysis.
Return explicit diagnostics for tested candidates, terrain failure,
review outcome and exhausted/budget status. Never change actor state.

## Verification and next step

12 synthetic JUnit cases: original priority and timing, shift, rotation,
shortening, bend, independent alternate schedule and reserved budget,
reject missing contact review, placement wall/travel, global budget and
wrong action, excessive warp speed/reviewer exception, diagonal
continuous subspans, and unequal phase grids. Local Java 17 compile and
minimal assertion runner 12/12; actual loader adapter CI pending.

The remaining TERRAIN.3 must implement a bounded execution-session
revalidation/interruption contract, and verified EF/CE world motion and
pair review adapters must be supplied before connecting candidate selection
to live execution. Do not cache terrain snapshots as model eligibility.
Measure refusal rate, accepted correction magnitude, residual contacts,
foot slip, and runtime cost in real Forge/NeoForge tests, not CI alone.
