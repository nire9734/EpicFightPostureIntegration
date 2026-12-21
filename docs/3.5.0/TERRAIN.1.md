# TERRAIN.1 — paired terrain-path validation foundation

Baseline: PAIR.1, e00607dac4d3d01155efdd1e89ba15f7208aff81.
CI 50813213911 (Forge, NeoForge, Windows all successful).

## Existing placement

Both supplied CE binaries (Forge 2.3.8.1 and NeoForge 2.3.8) use
calculateExecutionPosition -> findPosAround -> canStandHere.
canStandHere obtains the executor's bounding box dimensions, probes block
collision shape and calls Level.noCollision for the candidate AABB.
This is placement validation, not an animation-lifetime path certificate.
ExecutionTask starts both animations and has an empty onTick (PAIR.1).
EFPI's existing ExecutionRange retains CE standability and limits final
travel for generic large-Mob placement. Keep that logic, ride safety,
native/custom paths, and all previous runtime gates unchanged.

## Common validator

TerrainPathValidator receives two explicit, verified entity-origin traces in
world coordinates, actual origin-relative collision envelopes, movement
phases, and a bound on deviations between knots. Do not substitute sampled
visual FK root points from PairMotionPlanner for physical entity positions.
PAIR.1 provides separate origin/root preview paths; future CE/EF adapter
must prove model-to-world conversion, real root-motion application, pose
size changes, placement before playback, and animation clock/phase mapping.
Evidence strings identify caller provenance; they are not certificates.

Check both actors at their start and end, and every consecutive span.
The union of endpoint AABBs expanded by the explicitly bounded deviation
is a conservative *continuous* envelope; it may reject safe diagonal
paths but cannot skip a thin wall or narrow hole merely because the
endpoints are clear. The probe returns actual collision-shape top boxes,
fluids, and third-party obstacles. Reject intersections. Grounded
spans require complete horizontal swept footprint coverage by the union
of support rectangles in the permitted vertical band. This is stricter
than center-point support, handles multiple adjacent shapes and exact
slab heights, and excludes partial ledges for large actors. Stair/step
paths need verified height transitions; a straight sweep through a step
is rejected rather than assuming vanilla step-up. Explicit airborne or
carried spans do not lock feet down; still check obstacles and require
safe initial/final footing. Unknown phases or paths are not authorized.

MinecraftTerrainProbe uses shared Mojang-mapped APIs in both loaders:
server-thread and same-world checks, build-height and full world-border
bounds, loaded chunk halo, actual getBlockCollisions shape AABBs, fluid
cells (including waterlogged blocks, conservatively whole cell), and
third nonspectator entity bounds. Actor pair mutual overlap is excluded
from the obstacle list because paired contact is intentional. It does
not load chunks explicitly. validateCurrent additionally requires both
pre-placement origins to match live actor positions and collision
envelopes to include their current AABBs. Construct a new probe per
candidate; budgets cap per-query cells, cumulative cells, shape count,
samples, and support work. Any unavailable result or exception refuses
the detached candidate, never approves playback.

## Limits / next work

Snapshot only, not a cached model eligibility decision or runtime
authorization. No mutation of guards, animation, entity position, AI,
movement, gravity or damage. No automatic enabling/disabling existing
Mob coverage. Actual path/phase generation and invocation are not yet
wired; runtime cliff bug is not fixed by this infrastructure alone.
TERRAIN.2 will search bounded positions/orientations and revalidate;
later execution integration needs immediate pre-start and bounded ongoing
checks when terrain/actors change, safe interruption and cleanup.
Need actual loader game tests of support collision contexts, dynamic
doors/pistons, fluids, large actors, cliffs, partial block geometry and
moving obstacles. World collision checks are not visual mesh collision,
weapon sweep, block hazard tag, or a proof of future world safety.
Context-sensitive/modded collision shapes may depend on actual actor
position; verify these before live use. Grounded nonzero vertical
deviation can conservatively reject valid paths. Intentional flight or
underwater executions require reviewed provider policies; fluid is
currently rejected and initial/final support is mandatory.

Ten synthetic JUnit tests cover ground union, end/victim cliff,
mid-path hole, wall/ceiling, slab height/large footprint, fluid/third
entity, explicit airborne and landing, unavailable/unknown/changed
world, deviation/duration/budget, and step/drop. Local Java 17 compile
and minimal runner 10/10, actual Minecraft adapter compilation and
loader CI pending. No CE assets redistributed, no added dependencies.
