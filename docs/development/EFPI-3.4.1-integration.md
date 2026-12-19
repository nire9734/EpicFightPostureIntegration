# 3.4.1 integration validation candidate

This is a test branch, not a release. The version label is `3.4.1-integration.3` for both loaders.

- Main baseline: `f65b88286718fb683e25f93405b7da010e277c24`
- First parent (current execution-state fix, includes golem, parry, and Ignis/More Hitboxes admission): `de801d9edfa15518684aafefbf9bffc79c82c575`
- Second parent (Forge Resurrection guard-break arbitration): `ac135063855fb98cd18953f43d16f3e5c0309039`

The historical addon-compatibility experiment is deliberately not merged: its original Merlin Ignis preview animations and commands are separate from the current Ignis admission fix. The standalone Golem and Ignis fixes are already ancestors of the first parent.

Merge resolution: keep both CI branch triggers and all regression methods. Guard-break arbitration must exclude already-running CE tasks and independent victim playback, even if the execution-state fix retains the broader BROKEN render grant. All existing native playback and configuration behavior remains under its original owner.

Validation: full Forge/NeoForge CI and Windows bootstrap on this branch; then live Golem, Ignis, parry, and execution-state regressions, plus CE + MEA + Resurrection on both loaders with the setting enabled and disabled. NeoForge's `cdmoveset-2.0-neoforge1.21.1.jar` exposes the same static `Execute.executeTarget(Player, Entity)` entry point as the inspected Forge build. Both optional Mixins delegate to one shared arbitration implementation; the local server setting is `compatibility.resurrection_execution_compatibility` (default true, fail-closed until valid config). Live validation on both loaders is still required. Do not publish or merge main until integration validation is accepted.


## EXEC.AI — bounded victim-only protection

Analysis baseline: dcd81db9d04d927e1c8ebbe73042953d6e0d44d9.
Inspected Legendary Monsters 2.2.4 Forge 1.20.1 (SHA-256
e5910b0b0a7aa5442ec83a827d08e0609f20041a04e22a656835bb419bf042d9).
Cloud_GolemEntity.tick -> updateWithAttack -> AreaAttack -> hurt and
PossessedPaladinEntity.aiStep -> UpdateWithAttack -> SideAreaAttack / StabGrab -> hurt
run independently of the EF animator. IAttackGoal.stop and IStateGoal.stop reset
native attack state/timers; stopping arbitrary goals would change boss state.
LightningBoltEntity and SoulPillarEntity carry the caster in attributable damage
sources. No Legendary Monsters class is linked or modified.

- On adopted CE confirmation, establish a separate weak, exact task/actor lease
  independent of Posture pool and EFPI patch ownership. Non-player victims only.
  Same-level/live object identity and native registry ownership; bounded playback
  tail (100 ticks) and absolute declared task duration + tail deadline; no re-arm
  after release. Release on entity leave, replacement, expiry or failed probe.
- Forge LivingAttackEvent / NeoForge LivingIncomingDamageEvent cancel outgoing
  damage from the protected actor, including attributable projectile damage.
  Preserve self damage, other actors, environmental/unattributed damage and CE
  EXECUTION/EXECUTION_FINISHED tags. Never set invulnerability.
- Restrict goal intervention to native GoalSelector call sites. Prevent start
  and tick of exact standard vanilla melee/ranged goals; skip base Mob melee
  call and new owner-proven Projectile joins within recognized vanilla attack goal families only. Do not remove,
  stop, change flags, or pause unknown goal classes or alter timers. No cancellation
  of loaded projectiles or arbitrary custom spell entities. A custom attack from
  a Mob tick outside native goal scope is not guaranteed to stop spawning;
  attributable damage is still covered. No guarantee for unrelated effects,
  direct health setters or unattributed damage.
- Pause native navigation/move/jump controller tick calls during the lease,
  zero only native directional input/jump intent; no position teleport,
  velocity clearing, yaw change, goal reset, NoAI, or animation/event hooks.
  CE/EF position corrections and root motion remain native. Custom movement
  outside these call sites is not universally intercepted.
- Optional vanilla call-site injections (require=0) avoid blocking startup
  if a loader or addon changes a method. Runtime hook application and per-lease
  diagnostics (DAMAGE_BLOCKED, NATIVE_MELEE_BLOCKED, STANDARD_GOAL_BLOCKED,
  NATIVE_PROJECTILE_BLOCKED, NATIVE_MOTION_BLOCKED) require actual game tests.
- Validation: both loaders, native EF patch and EFPI lightweight patch, normal
  attacks before/after, failed CE start, assassination/normal/force, nonlethal
  tail, lethal/leave, other attackers and CE damage/effects, vanilla melee/ranged,
  Cumulonimbus and Possessed Paladin including phase transitions and spells,
  no-Resurrection and CE+MEA+Resurrection coexistence. Verify movement relative to
  actual animation and CE placement, never infer full AI freeze from damage gate.


## DEBUG.BREAK — operator posture command

`/efpi posture break` (permission level 2; player execution source; Forge and
NeoForge). The existing OP4 `/efpi_reports` command is unchanged. Raycast from
the player's eyes along their view vector for at most 32 blocks, against actual
Mob bounding boxes, choosing the nearest Mob strictly before solid block
collision. Unsupported/dead targets are not skipped in favor of farther Mobs.
A missing target (including occlusion) reports failure. The command does not
run during normal ticks.

The shared engine invokes the same native guard-break transaction as ordinary
attacks/parries, without an HP hit or a pressure coefficient. It refuses
unsupported/dead/executing/already-broken/recovering targets, including active
execution task or playback and the victim protection lease. Native refusal
uses the normal recovery path; only confirmed NEUTRALIZE reports command
success. The command returns 1 on success and 0 on failure. Existing break
resistance bookkeeping and client synchronization remain intact.

Validation: shared engine tests for success, repeated command, recovery,
eligibility, task/playback protection, native rejection and interrupted break;
ray distance/occlusion ordering tests. Live verification on both loaders:
OP2 success, non-OP denial, player-only source, near/32/>32-block target,
wall occlusion, two aligned mobs, unsupported/dead/executing/broken targets,
zero HP loss, HUD synchronization and normal CE execution after the break.
