# EFPI 3.5.0 / MATCH.1 — structural skeleton assessment

Baseline: REGISTRY.1 ae11b2518d988405ebf9b7dc60c9cfa6b809266f.
CI 50746562050: Forge 1.20.1, NeoForge 1.21.1 and Windows bootstrap succeeded.

## Scope

Portable inventory consumer; no gameplay integration, changes to patches, posture
eligibility, animation assignment, dependence on optional mods, or new network state.
No bodies, meshes or animation assets are redistributed. Existing humanoid rig and
retarget code remains unchanged; this layer handles already extracted EF armatures
of arbitrary topology and is separate from renderer/model extraction.

## Feature extraction and index

Each unique source skeleton attached to an animation asset is converted once per
index construction. Target features are computed once per query (or reused for
an identical indexed fingerprint). SkeletonFeatures uses the EF OpenMatrix4f field
convention, verified in both target EF JARs: m30/m31/m32 are translation.
Accumulated parent bases convert local offsets into bind-space edges and relative
positions. Root translation does not represent body size and is excluded.
Non-affine, singular, excessively small basis or unbounded geometry is reported.
Features include joint count, max depth, leaf and branching counts, histograms,
name-independent canonical subtree signatures and local axes. No class/name of
Mob or AABB/height is used. SHA-256 signatures sort child signatures to be
independent of sibling order and joint IDs.

SkeletonMatchIndex buckets by joint count (min ratio 0.70), then filters depth,
leaf and branch bounds before more detailed comparison. This is a conservative
initial search policy, not a universal anatomical cutoff. It avoids per-animation
comparisons. Invalid or structurally excluded sources are not silently promoted.
Index is immutable in effect after construction; create a new instance when the
registry snapshot changes, including new observations within the same generation.
Long-lived incremental caching/sync is CACHE.1, not activated by this change.

## Mapping and evaluation

Reference -> target is directional. Exact bind, complete same-tree correspondence,
source embedding with extra target branches, missing source joints, ambiguous
mapping, invalid geometry, insufficient dimensions and structural mismatch are
distinct results. Name identity and unique normalized name matches are used only
within corresponding parent branches. For equal topologies, uniquely shaped
remaining sibling branches can match even with different names. Ambiguous
symmetric branches are deferred, never matched by numeric joint ID, ordering or
arbitrary tie breaks. Non-isomorphic trees can match if the smaller tree is
unambiguously embedded by named parent-child links. A missing source joint is a
diagnostic, not a full-mapping candidate. Inserted intermediary joints, materially
different chains and unresolved semantic correspondence remain deferred.

Metrics are normalized to [0,1]: topology coverage 30%, relative segment
proportions 35%, relative bind layout 15%, world edge direction 10%, local axis
direction 10%. Median log segment length ratio estimates uniform size difference;
per-segment deviation, worst relative stretch, zero-length inconsistencies and
handedness changes are exposed separately for subsequent validation. Scale estimate
does NOT scale an animation. A complete map is a candidate for clip checks, not
permission to reuse a clip; mismatched handedness or collapsed edges are flagged.
Weights and bounds are initial heuristics pending representative runtime data.
No geometry score proves anatomical semantics, attack/support functions, limits,
motion or contact quality. A matching fingerprint does not bypass geometry checks.

Results sorted exact first, then complete correspondences by score, then deferred
assessments; source fingerprint is deterministic tie break. Full correspondence
does not constitute Posture eligibility. MATCH.2 will filter by independent role,
clip-specific required joints, runtime constraints and paired motion, followed by
RETARGET/CONTACT/PAIR verification. The 3-role eligibility gate remains unchanged.

## Fixtures / verification

Synthetic tests cover scaled and elongated limbs, world transforms, root translation,
extra/missing joints, renamed unique branches, symmetry ambiguity, different trees
of equal joint count, arbitrary spider/dragon topology, malformed/singular and
mirrored axes, immutable deterministic index results and duplicate asset IDs sharing
one source skeleton. Real EF dependency JAR fixture tests read six existing raw
model JSON files without copying them into EFPI. Raw matrices are transposed to EF
field order; they are not live Armature instances (EF also applies a root basis
conversion in the actual loader). Both supplied EF JARs were inspected:
biped 20 joints, enderman 21, vex 17, iron golem 15, spider 11, dragon 38.
Biped's named hierarchy is contained in Enderman with additional Head_Top.
These data support testing mixed biped/Enderman candidate discovery without
admitting Vex/spider/dragon as interchangeable with bipeds by name or height.
Raw fixture assertions and Java compilation are for CI; real runtime playback is
not exercised in MATCH.1.
