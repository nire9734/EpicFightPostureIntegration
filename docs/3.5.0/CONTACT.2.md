# EFPI 3.5.0 / CONTACT.2 — bounded support correction preview

Baseline: 790863caa1ba93473bbd5b49fc595deb91e56e8e (CONTACT.1 fix).
CI 50782103947: Forge 1.20.1, NeoForge 1.21.1, Windows bootstrap succeeded.

## Scope and trust boundary

ContactCorrection is a common, detached, model-space correction solver.
It consumes the original and retargeted plain clips, matching sample grids,
each rig's actual weighted surface, a common floor plane, explicit phase
windows, explicit source-to-target material-point correspondences and limits.
It makes no runtime modifications to Mob/Player, physics, AI, animation
registration, original keys, duration, interpolation, events, networking
or eligibility. No new required mod. Root offset here is pose/model offset,
not teleport or entity root motion. The partner, terrain, external root
motion, blend in/out and authoritative mesh/phase provenance are not certified.
This is not a native StaticAnimation replacement.

No automatic claim that a joint, named region, low vertex or similar skeleton
is a support surface. A provider/metadata layer must identify semantic points,
real body geometry, phase intent and permitted hinges before use. CONTACT.1
geometry inferred from an unknown phase still cannot authorize correction.
Ground, airborne, carried and unknown windows remain separate. Explicit
anchors map a source region/point to a target region/point; a region name
match alone is insufficient. Mesh evidence only, no joint proxies.

## Algorithm

1. Analyze original and transformed clips using identical CONTACT.1 settings.
   Reject unmatched/ambiguous regions, unknown points, nonmatching sample
   grids, invalid rig/geometry or unknown/root correction hinges.
2. Extract consecutive GROUND_ALLOWED, STATIONARY, nonpenetrating source
   segments with the same material point. Require minimum interval duration;
   reject an entire run if cumulative source point displacement exceeds the
   declared source drift. Retain only spans with enough time for both
   transition ramps (except at clip boundaries) and a support plateau.
3. For each span, take the target point's original horizontal position at
   the span start, project it to the caller's plane, and keep that position
   as the lock target. Do not copy absolute coordinates from the smaller
   or larger source body. Smoothstep blends the anchor goal in/out INSIDE
   the demonstrated contact span; correction must be exactly zero outside
   allowed phases. A clip-start/-end correction can be nonzero and requires
   playback blend/placement review.
4. At each sample, solve all active goals together. With chosen joint angles,
   the least-squares root translation is the average of anchor residuals,
   projected into a bounded model-space ball. If necessary, bounded
   deterministic coordinate search adjusts provider-declared single-axis
   joint rotations, using actual FK/weighted vertex positions for each
   trial. The axis is in local bind coordinates; correction precedes
   the original active rotation, preserving original translation/scale.
   The EF inverse quaternion convention fixed by CONTACT.1 is retained.
   No root hinge, no stretching limbs, no arbitrary translation of
   individual joints. This is a limited rotational IK solver (not general
   unconstrained multi-axis IK or anatomical limit certification).
5. Enforce maximum root correction and velocity, each hinge's relative
   angle and angular velocity, and anchor residual (at most floor-height
   tolerance). These are caller limits, capped conservatively at root
   distance 2 model units, root/angular speed 20 units/radians per second,
   hinge range 30 degrees in either direction. A bounded solution that
   fails the residual limit is rejected, not silently accepted.
6. Store the result as a separate immutable, exact-clip-bound correction
   curve. Root vector and hinge angles interpolate linearly between samples;
   original TRS channels remain sampled by CONTACT.1. The curve changes
   sampled model poses through ContactPoseSampler, not event timing. At
   unknown/carried/airborne boundaries both segment endpoints must have
   zero adjustment. Sampled velocity is bounded; acceleration continuity
   and engine blend transitions are not guaranteed.
7. Reanalyze the corrected complete supplied surface on the same grid and
   additionally at every inter-sample midpoint. Reject new/deeper minimum
   penetration in any region (also at both sampled endpoints), invalid
   geometry or budget overflow. At full blend, verify each actual anchor
   at endpoints and midpoint, near-plane height, normal and tangent speeds,
   and no penetration in the supporting region. Verify blended anchor
   residual at midpoints. Unrelated pre-existing penetration can still
   remain; this does not prove whole-body collision freedom or physical
   support stability. A result is either a detached preview with before/
   after observations or no curve; no partial correction is returned.

## Limits and performance

Maximum 16 anchors, 8 declared hinges, 256 spans, 14 coordinate-search
iterations, 8 million estimated solve work units. Existing CONTACT.1
4096-sample / 4 million skinning work limits apply to each analysis.
Midpoint validation must fit the budget, not silently drop checks.
Analysis and solving are explicit and never repeated per gameplay tick.
Cache identity in CACHE.1 must include both clips, both actual surface
identities, coordinate plane, phase metadata version, anchors, hinges and
limits. Skeleton fingerprints only are insufficient.

The curve is useful for later PAIR.1 and diagnostic visualizations. It
cannot be bound to a different clip. It does not bake new native keyframes:
preserving original channel interpolation (especially rotation) and events
is important. The eventual live adapter must independently demonstrate
equivalence and correct root/pair ownership, collision handling and cleanup.

## Verification

Local pure Java source/target 17 compilation with JDK 21 and assertion
shim: nine new synthetic correction tests plus seven previous contact
tests passed. Cases: float/penetration, horizontal slide and preservation
of target starting position, excluded/unknown phases and blend, conflicting
multi-support root-only refusal and hinge success, unrelated mesh
penetration and excessive velocity refusal, cumulative source drift and
proxy refusal, eight-leg simultaneous supports, foot-to-back transfer,
midpoint budget rejection. Existing native EF FK parity test is unchanged.
Actual installed Biped/Enderman fixture additionally verifies unknown
animation intent rejects a proposed anchor correction rather than
creating a grounding curve. Complete loader CI and in-game preview still
required. No authoritative phase/anchor metadata was inventively assigned
to an external clip.

## Next

PAIR.1 should model executor and victim simultaneously, treating contact
correction as a constraint input, not an independent unconditional offset.
Define contact roles and authoritative pair timing/relative transforms;
preserve damage/event alignment. Terrain and direction handling, runtime
clip adapter and synchronization remain separate. Generic non-humanoid
support is structurally supported by the solver but no new Mob is enabled.
ELIGIBILITY.1 must wait for independently validated three actions, asset
provenance, actual geometry, safe playback, and regression verification.
