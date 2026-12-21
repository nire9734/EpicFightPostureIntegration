# EFPI 3.5.0 / MATCH.2 — independent action discovery

Baseline MATCH.1: 2bccdb6787d264d6cd44e68a47cf50a8244be8c9.
CI 50748669582: Forge, NeoForge and Windows bootstrap succeeded.

## Discovery boundary

AnimationCandidateIndex consumes an immutable registry snapshot and MATCH.1's
unique skeleton index. Guard breaks are grouped by source skeleton and asset ID;
executions and rear assassinations retain their individual real CE type IDs
and complete attacker/victim pair descriptors (offset, yaw, ticks). Never infer
an action from the path or animation class. A guard break does not imply an
execution, and an execution does not imply an assassination. Multiple pairs
sharing a victim asset are not collapsed. Conflicting descriptors for one action
and registered type ID are rejected. Unknown inventory clips are not searched
as action candidates.

Query accepts the target skeleton and optionally the executor skeleton and native
source identity. Every full victim mapping is checked against the clip's track
names. For paired actions the executor must currently have the exact registered
attacker bind skeleton and inspectable tracks; no automatic attacker adaptation
is attempted. Geometry review flags (handedness or collapsed edges) defer the
candidate. Missing source joints and ambiguous topology remain deferred in the
MATCH.1 assessment list rather than assuming an unanimated missing joint is safe.
All three action results are independent. Exact bind precedes retarget-required;
within the same tier, a native evidence hint precedes similarity score, with
deterministic IDs as tie breakers. Native hints only identify previously observed
patch role or an identical observed pair descriptor, not a weapon/state guarantee.

ClipRequirements reports available/unavailable/invalid track metadata and clip
duration. Runtime reader resolves the registered EF accessor again and validates
asset ID, class and skeleton, checks track names, nonempty tracks and finite
monotonic keyframe times. The budget is 512 tracks and 200,000 keyframes per
clip; larger/unavailable/procedural clips fail closed. No pose sampling, transform
or motion analysis is done here. Reading may invoke EF's own lazy clip loading;
it is limited to shortlisted assets during explicit discovery, never a tick
or startup-wide clip sweep. Metadata is cached once per asset per index.

## Native dynamic CE types and cross-mod sources

Both supplied CE JARs were inspected: player-initiated tryExecute calls
ExecutionHandler.getExecutionType(LivingEntityPatch,LivingEntityPatch), and
tryAssassinate calls ExecutionTypeManager.getAssassinationType with the same
patch parameters (Forge overload delegates to its aimed overload).
A WrapOperation in each existing loader ExecutionRangeMixin observes the return
at those call sites. Original operation runs exactly once; the same Type object
is returned without modification even if observation fails. No new resolver
probes and no forced-execution inference; these are actual selection attempts,
not proof of successful placement, event acceptance or playback.

ObservedPair stores action, attacker and victim asset IDs, native source entity
IDs, patch classes, exact source armatures, offset, yaw and ticks. Only existing
registered accessor identities and exact source armatures are accepted. No Type
or entity object is stored, no synthetic registered ID, no reflection into the
CE private maps. Limit: 4096 distinct observations per registry generation.
Repeated descriptors are deduplicated. Dynamic observations without a reusable
binding are surfaced as OBSERVATION_ONLY, never as preliminary candidates.
Independent non-CE execution systems need an explicit provider adapter later.

A Mod B patch applied to Mod A's mob can provide a guard role, or reveal actual
native execution/assassination pair assets; Mod C's different mob can discover
those assets by skeleton, not by Mod A's entity ID. Registered CE pairs may be
preliminary candidates for a different target; dynamic pair observations need
a separately verified provider binding. Runtime conditions such as weapon,
damage events, source-specific rules, death animation mapping, provider license
and use conditions are not established by a registered ID or observation.
Never reconstruct CE Type from metadata; resolve original Type and preserve
its death mapping and runtime contract in subsequent stages.

## State and cost

Snapshot revision advances when new skeletons, assets, roles, pairs, observations
or inventory completion are recorded. A lazy index is rebuilt for changes
within a generation as well as after the server lifecycle clears it. Runtime
discover(targetPatch, executorPatch) is an explicit optional server-only entry
point, not connected to gameplay/eligibility. Candidate lookup uses per-skeleton
role/pair buckets; track reads only for plausible candidates. Query results are
not yet cached across models; full CACHE.1 and synchronization remain later.
Initial observation hooks do not load clips. No optional mod linkage.
No changes to normal AI, guard-break reapplication, Posture/HUD, movement,
execution range or playback. Mixin hooks require=0 for other CE versions;
runtime injection/behavior still needs both-loader game verification.

## Verification and next steps

Synthetic tests cover mixed providers and reference rigs for all three roles,
Mod A/B/C source independence, native priority hints, absent/invalid attacker
track information, unknown tracks, dynamic observation-only and action isolation,
duplicate registered type conflict, multiple pairs sharing a victim/different
timing, lazy track deduplication, deterministic results and missing source joints.
All tests run in both loader CI source sets. Local environment lacks javac/Gradle;
CI compilation and tests not yet verified for this commit.

RETARGET.1/2: actual per-joint bind-space conversion, dimensions, axis/limit
validation and clip continuity; index candidates still lack safe playback proof.
CONTACT/PAIR: support intervals, timing/contacts, root motion, original CE Type
and player side event/position validation. ELIGIBILITY.1 only enables when three
validated actions are available; allThreePreliminary is explicitly not this gate.
No MEA required; no assets redistributed; no release/main merge.
