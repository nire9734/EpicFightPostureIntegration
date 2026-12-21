# TERRAIN.3 / YAW.1–2 — managed session and heading contract

Baseline TERRAIN.2: c5ff37f35370bc8da5d5875c82fbee5198d1373e.
Formal CI 50835434166: Forge, NeoForge, Windows successful.

## YAW.1 actual code inspection

Existing ExecutionYawProtection and ExecutionYawLease are for confirmed
Mob victim clips (own golem/spider and eligible CE standard clips).
They respect turningLocked, correct entity/body/head yaw around Mob
tick/AI, let remote clients follow native entity yaw, and release on
clip/state change. They do not manage the player's model yaw. Existing
ExecutionTaskStartMixin confirms adopted native task only after CE
placement and both playback calls return. ExecutionTaskState, native
registration observation and victim protection already track exact task
and playback identity; do not replace them.

Both supplied CE JARs call LivingEntityPatch.setYRot for executor and
victim before synchronized playback. Both inspected EF JARs implement
PlayerPatch.getYRot/getYRotO using modelYRot/modelYRotO; setYRot delegates
to setModelYRot(yaw,true), and getModelMatrix uses model yaw (vehicle
body yaw if mounted). ServerPlayerPatch.setModelYRot(...,true) broadcasts
EF-native model yaw to player and trackers; LocalPlayerPatch can send
CPModifyEntityModelYRot, and the server handles model-yaw changes.
ActionAnimation also reads/writes patch yaw. This establishes plausible
overwrite paths, not a reproduction of the reported camera drift for
every clip. Actual root-motion/attack/camera/packet traces still needed.
Do not simply pin camera or suppress every setYRot, since authored turns
and other mods' valid state changes may use these channels.

Both CE TickTaskManagers iterate, tick and remove finished tasks, with
no audited public arbitrary cancellation API. ExecutionTask.onTick is
empty; onFinish releases native state and applies protection. Do not
remove map entries, fake time, call onFinish twice or clear another
mod's state. A verified managed cancellation adapter is required.

## TERRAIN.3

PairExecutionSession starts only from a reviewed TERRAIN.2 candidate.
prepare requires unchanged actual pre-placement origins and body bounds,
matching heading lifetime, and a new full terrain check. advance requires
an exact adopted task/pair clip identity, valid actors/world, monotone
provider clock and successive server ticks; initial model yaw must match
the declared CE initial heading. Current actor origin and collision
envelope must agree with reviewed motion. Each movement tick checks a
bounded short future interval, not the full animation or bone analysis.
The window includes live origin and all intervening reviewed knots, with
component-wise expansion for minor drift and unchanged span uncertainty.
Ground remains mandatory at full path endpoints. Interior airborne or
carried phases are not forced to ground; collision/fluid checks remain.

Budget: up to 256 knots per actor window, 520 world queries and 16384
estimated queried cells, horizon at most 0.5 s, bounded tick lifetime.
A missing world, changed body/clock, unsafe terrain, actor invalidity,
task replacement or playback change yields ABORT_AND_RELEASE exactly
once. Normal completion yields RELEASE; stale identities and duplicate
ticks yield IGNORED (no new authorization). No automatic mid-animation
teleport or recovery movement is invented. Expiry/exception fail closed.
ExecutionSessionObservation is a read-only actual CE/EF server adapter
reusing TaskView, nativeTaskFor and matching playback. It checks online
server players, world, generation, clip IDs, bodies and patch yaw.
Capture failure must cause matching-session interruption, not approval.
It never mutates task registration or game state.

## YAW.2

ExecutionHeading stores the externally reviewed EF base yaw plus
continuous authored external heading offset on the original clock.
No camera/head/pitch values are inputs; no bone/root rotation rewrite.
Provider must distinguish external heading changes from bone rotations
(already represented in the animation), map shared pair yaw to EF
degrees, and verify against actual CE start. Constant external offset
is appropriate only where verified; explicitly authored turns remain.
ExecutionHeadingMirror models connection-local epoch + session identity
+ monotonic update sequence: stale/replaced/ended updates cannot revive
or clear another session. Interpolation is unwrapped, including full
turns. This is a data contract, not a network packet implementation.

No existing Mob yaw lease or native animation is modified. No new live
player yaw writer, cancellation hook, network channel or automatic
eligibility update is activated. Runtime integration needs exact motion
clock/trajectory and phase adapters, ownership-scoped EF model heading
writer and release, handling of native model-yaw packets and authored
rotation, client observer synchronization, and verified CE cancellation/
posture cleanup (including death/disconnect/dimension change). Do not
call disableModelYRot unconditionally: EF or an addon may own it.
Use the existing native protection lifecycle and avoid overlapping
Mob corrections. Snapshot success never authorizes unverified playback.

## Verification

12 new synthetic JUnit cases: heading/native completion, dynamic hole,
wall/fluid, airborne support, stale/duplicate ticks, replacement/
disconnect/skipped clock, body expansion/drift, pre-start invalidation,
early finish/expiry, mirror epoch/sequences, unavailable world, small
horizontal drift and initial-heading mismatch. Local Java 17 compile
and minimal assertion runner: 12/12, plus prior terrain 10/10 and search
12/12. Both loader CI and actual dedicated/client runtime tests pending.
