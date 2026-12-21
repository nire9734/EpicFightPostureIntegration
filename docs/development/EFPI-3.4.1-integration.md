# 3.4.1 integration validation history

This document records the integration candidates and release preparation. The initial candidate was `3.4.1-integration.3`; the final release build label is `3.4.1` on both loaders. Publication requires successful final CI and accepted final live checks.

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


## EXEC.MOTION / EXEC.EFFECT — independent action boundary

Baseline 35aeaa856132f6866b4252d79cef27608cdcbcfe. Live Forge 1.20.1
integration.4: three CE executions confirmed for Possessed Paladin; user
reports no HP loss, but native jump and sweep effects continued. No
animation playback correction in this change.

Static inspection Legendary Monsters 2.2.4: PossessedPaladinEntity.aiStep calls
UpdateWithAttack on both sides. That method and jumpTowardsPosition use
setDeltaMovement(Vec3/DDD); m_20256_/m_20334_ are the two setters, not push.
createSweep and UpdateWithAttack call Level.addParticle with registered
legendary_monsters:soul_sweep and soul_sweep_red. CE ExecutionTask inspected
Forge 2.3.8.1 / NeoForge 2.3.8; do not intercept position, teleport, move or
root motion. Both MC mappings expose Level.guardEntityTick, velocity setters,
push, and particle methods.

- Wrap the actual level tick dispatch, not a base Mob tick. Scope an exact
  protected Mob and unwind even on throw; nested unprotected dispatch clears
  the frame. Caller proof uses only a bounded class/method stack on matching
  protected tick actions: direct mod entity hierarchy, vanilla entity tick
  chain and level tick dispatch. Unknown helper/goal/event/animation callbacks
  are deliberately not suppressed. No external forces or other actor writes.
- Cancel only independent acceleration/redirect at velocity setters and
  impulse APIs. Permit damping/stop; no velocity clearing, positional lock,
  custom attack state writes, Goal changes or whole-tick cancellation. Existing
  damage protection unchanged.
- Direct owner-proven new Projectile addFreshEntity only, no generic custom
  spell entity deletion. Exact audited attack particle IDs from bundled
  efpi/attack_particles.txt; no Java dependency on Legendary Monsters and
  no wildcard classification. Source-side only, never cancel received
  particle packets or proximity-based effects. Unknown particle IDs remain.
- Add separate server-confirmed protection message, entity ID + UUID,
  immediate start/release, 10-server-tick heartbeat, start-tracking snapshot,
  2-second client safety expiry, unload/leave/logout cleanup. No use of HUD
  broken flag and no animation change. Protocol epoch advances to 3.4.1:
  update server and client together; old 3.4.0–integration.4 network peers
  incompatible. No saved-world format change.
- Optional Mixin call sites require=0; actual application, runtime origin
  proofs and visual results still require live verification. Logs report
  server independent velocity/projectile/particle cancellation once per
  lease. Client-only particle suppression reports once per local grant (side=client).
- Validate Paladin and Cumulonimbus, normal AI and phase progression after
  release, player/CE placement, third-party impacts, normal and force
  execution, nonlethal tail, unrelated phase particles, new projectile
  owner and unknown spell effects, same/different level, reentrant tick,
  two clients (tracking joins), disconnect, and both loaders. Verify
  old/new network mismatch cleanly, not world migration.


## integration.6 — DAMAGE.2 execution strike diagnostics

Static inspection: EF 20.14.17, 20.15.2, 20.15.3, 20.15.4 and 21.17.3.1
share AttackAnimation.hurtCollidingEntities -> LivingEntityPatch.attack.
CE 2.3.8.1 Forge / 2.3.8 NeoForge supply execution tags, source phase indices,
damage multipliers, and a non-final-strike survival floor. Native mod hurt
overrides can reject a hit before loader events. Do not infer a guard from
a false result alone.

- Read-only synchronous strike scope verifies active CE task, executor/target
  identity, dimension, tagged source and expected executor animation.
  Nonmatching or nested attacks do not inherit a strike scope.
- The optional virtual Player.attack -> Entity.hurt call-site observes
  requested damage and native return without bypassing overrides. Event
  arrival/cancellation snapshots, CE-adjusted event amount, Forge committed
  loss or NeoForge Post amount, HP and absorption before/after, source phase,
  final flag, and EF result are reported in EFPI EXEC DAMAGE logs.
- Outcome is diagnostic only. No replay, forced health write, tag mutation,
  guard/phase reset, damage adjustment or network/saved data change.
  A missing optional hook is not a proven rejection; a net HP delta alone
  is not an attributed commit. No hit log during a confirmed animation is
  also not proof of a specific cause (no collision or missing hook possible).
- Test normal, multi-phase and lethal/nonlethal executions, active guard,
  parry, phase invulnerability, absorption, no collision, unrelated hits,
  no CE task, nested attacks and both loaders. Existing outgoing damage,
  motion, particles and posture policies remain unchanged.
- Live hook application and actual rejection cause still require real-game
  logs. No guard bypass is included in DAMAGE.2.


## DAMAGE.3 — reject-boundary evidence and validation gate

Analysis baseline: 0ef035a1a96d28fdce4f9740207f3dd94424c6e6 (integration.6).
This is a diagnostic/design checkpoint, not a damage behavior change.

- All five inspected EF versions (20.14.17, 20.15.2, 20.15.3, 20.15.4,
  21.17.3.1) already save the vanilla Entity.invulnerableTime, set it to zero
  around LivingEntityPatch.attack in AttackAnimation.hurtCollidingEntities,
  then restore the saved value on normal return. Do not duplicate that
  operation or assume a vanilla cooldown bypass solves this incident.
- Survival latest(4).log: 18 observed native strikes across seven task IDs;
  seven PRE_EVENT_REJECTED and eleven accepted with HP decreases. Five paired
  phase-0/1 sequences (ticks 447/453, 656/662, 854/860, 1808/1814, 2005/2011)
  each accepted phase 0 and rejected phase 1 six ticks later; each rejection
  returned false with zero incoming events and unchanged health. Two final
  strikes also rejected. An unobserved phase is not classified as rejection.
  Accepted HP losses with committedLoss=0 remain diagnostically unresolved;
  do not equate the event amount with actual HP loss.
- LM 2.2.4 PossessedPaladinEntity.hurt returns false before calling its
  superclass for anti-cheese, state 26, sleep, configured positive
  BossInvulnerabilityTime, block, and eligible native parry. The cooldown
  branch is independent of the DamageSource tags. A successful server-side
  superclass hurt sets BossInvulnerabilityTime to 10 when its config is
  enabled and the counter is nonpositive; its native tick decrements it.
  This strongly fits the six-tick failures but does not identify the exact
  branch at runtime or explain every final-strike failure.
- A native pre-event rejection cannot be fixed by modifying subsequent
  Forge/NeoForge damage events, and arbitrary custom Java hurt predicates
  cannot be safely bypassed by a universal damage tag. No unconditional
  super.hurt invocation, force HP write, global immunity reset, arbitrary
  field reflection, guard/phase reset, duplicate or delayed hit replay.
  Preserve normal CE tags, modifiers, survival floor, absorption, boss
  health caps, phase and death processing, third-party event ownership.
- Next discriminating validation: using the same integration.6 JAR, record
  the original LM setting labelled `Allow Possesed Paladin Invulnerability
  Time` (spelling as in the JAR). In a disposable test world, set this
  one setting false with the game stopped, restart, and repeat the same
  tachi execution against an awake Paladin on level ground in survival
  three to five times. Submit latest.log and the prior setting value; then
  restore it. The existing trace is the comparison baseline if the prior
  setting was true. If it was already false, report that before testing.
  The test isolates the enabled custom cooldown, not all guard or phase
  rejection reasons. It is not a proposed user-facing workaround.
- Implementation gate: choose a supported generic mechanism only for
  a demonstrated standard rejection path; verify both loaders and avoid
  changing normal attacks. If the only demonstrated obstruction is the
  custom cooldown or native guard, evaluate a narrowly scoped, optional
  compatibility boundary separately instead of falsely claiming universal
  coverage. No gameplay code changed at this checkpoint.


### DAMAGE.3 — cooldown-off live comparison

User reports original LM setting true, changed to false, and no player damage
during execution; sword swing audio and visual trails remained. Survival
latest(5).log has six confirmed tasks, 16 observed native strikes, 13 accepted
with HP loss, three PRE_EVENT_REJECTED. Compare by animation, not pooled rate:

- Evil Tachi / Resurrection tachi_execute: two complete phase-0/1/2 tasks,
  ticks 158/164/186 and 375/381/403; all 6/6 accepted. Both six-tick phase-1
  hits succeeded, versus 0/5 for the matching six-tick pair with cooldown on.
  HP 400->384 and 384->368. These A/B observations and the native branch
  establish the configurable cooldown as a demonstrated contributor.
- Kusabimaru / katana_execute: one task rejected both native calls (629/640),
  the other accepted both (887/898); 2/4 accepted.
- Netherite sword / light_greatsword_execute: 5/6 accepted, one rejected at
  tick 1208, 54 ticks after the accepted phase 0. All three remaining
  rejections were pre-event with unchanged health. Other native guards or
  protected states remain candidates; the exact predicate was not observed.
  Do not infer the cause from result=MISSED alone.
- The successful final tachi strikes still report eventAmount=57 but actual
  HP reduction=4, and committedLoss=0. Do not override native caps, phase
  handling or health semantics; this diagnostic discrepancy remains separate
  from native rejection.
- Protection logs: six native-motion and six client attack-particle markers,
  five server independent-velocity, five outgoing-damage-blocked, two
  projectile markers. These are once-per-lease markers, not suppression
  totals or proof that all effects ceased. User observed no player damage.
- Sound playback is not filtered by integration.6. LM UpdateWithAttack
  directly emits POSSESSED_PALADIN_SWING and GENERIC_ARM_SWING independently
  of the damage call; audio can therefore survive successful damage
  protection. Existing source-side particle filtering covers only the two
  audited IDs with proven owner tick context. Residual visual source/ID is
  unconfirmed. Do not mute all sounds, cancel particle packets, or
  suppress CE/EF execution effects.
- Proposed next boundary (pending separate approval): shared, invocation-local
  confirmed-strike predicate with optional audited adapter for the LM 2.2.4
  cooldown read only, without changing the field, configuration, normal
  attacks, phase, anti-cheese or sleep guards; version/target mismatch fails
  open. This is explicitly Mod-specific, not universal. Further rejection
  predicates require separate evidence and decision; no blanket native
  guard bypass. For effects, evaluate the existing owner-proof mechanism
  with exact audited attack sound IDs and source diagnostics for residual
  particles; unknown effects remain visible.
- Restore the original LM configuration for subsequent development tests.
  No gameplay code or published artifact changed in this checkpoint.


## integration.7 — DAMAGE.3 residual native rejection probes (diagnostic only)

User approves a generic-first execution-damage boundary plus narrowly scoped
mod adapters. Sound and particle generalization are separate future work.
Baseline 61421338bca9a7bc36f846a00446293d032d4c28.

### Standard path

Both inspected CE builds (Forge 2.3.8.1, NeoForge 2.3.8) already populate
ExecutionPhase SOURCE_TAG with BYPASS_DODGE, GUARD_PUNCTURE, UNBLOCKALBE
(EF's spelling), EXECUTION and final EXECUTION_FINISHED. Both also include
combat_evolution:execution in Minecraft bypasses_shield damage-type data.
Together with EF's existing temporary vanilla hurt cooldown reset, this
rules out redundant blanket standard guard/cooldown changes as the first fix.
Third-party listeners can still cancel, and missing tags in other execution
sources must be diagnosed rather than assumed. The three remaining LM
rejections reached the virtual hurt call but no loader incoming event.

### Native rejection map

Inspected LM Forge file SHA-256
e5910b0b0a7aa5442ec83a827d08e0609f20041a04e22a656835bb419bf042d9.
Its mods.toml version is literally 1.20.1, not the distribution's 2.2.4
label; therefore never interpret a return ordinal by mod metadata alone.

| Boundary | RETURN ordinal | Bytecode offset | Meaning in the inspected JAR |
| --- | --- | --- | --- |
| LM_PALADIN_HURT | 0 | 30 | vertical anti-cheese OR state 26 OR sleep |
| LM_PALADIN_HURT | 1 | 57 | configured custom hit cooldown |
| LM_PALADIN_HURT | 2 | 100 | native block |
| LM_PALADIN_HURT | 3 | 210 | native parry |
| LM_PALADIN_HURT | 4 | 264 | superclass result |
| LM_BOSS_HURT | 0 | 16 | special damage-source branch, superclass result |
| LM_BOSS_HURT | 1 | 104 | source/type rejection |
| LM_BOSS_HURT | 2 | 140 | target-distance anti-cheese |
| LM_BOSS_HURT | 3 | 225 | ordinary superclass result |
| LM_MONSTER_HURT | 0 | 8 | native entity predicate rejects |
| LM_MONSTER_HURT | 1 | 15 | Minecraft superclass result |

A false result at a delegating return is not proof of its own rejection.
For combined Paladin site 0, all three protections are intentionally
preserved. IAnimatedBoss uses totalDamageTaken-backed health, caps incoming
amount before delegating, and owns adaptation bookkeeping; preserve this
and its custom damage/death semantics. No event amount should be blindly
reapplied as HP loss.

### New read-only diagnostic build

Shared ExecutionDamageTracker.nativeReturnSite uses the existing exact
victim/source invocation, nativeDepth=1, single native call and
nonambiguous strike. Optional Forge @Pseudo probes observe RETURN ordinals
of the three audited LM methods, do not cancel, mutate, invoke additional
native predicates, or use reflection. Logs identify task, target, phase,
boundary, ordinal and return value; ordinal meanings are valid only for
the audited JAR. Missing optional hooks are not evidence of a branch.
Both SRG and named selectors are supplied; actual application requires live
verification. NeoForge has shared diagnostics only; no unsupported LM
class assumption. No gameplay, configuration, network or world data change.
The new version label is integration.7 on both loaders.

### Next implementation and test gate

DAMAGE.4: refactor/extend strict invocation-local authorization into a shared
boundary that permits exactly the audited attack and refuses unconfirmed,
foreign source, wrong victim, nested/reentrant, ended, dead, or client calls.
Default preserve; adapter-specific predicate bypass is never permission
to replay damage or alter health. Verify positive/scope/reentry/failure
cases. DAMAGE.5: evaluate optional LM cooldown read substitution only
against a verified compatible target; distribution metadata alone is
insufficient for behavioral interception. Do not bypass native block/parry
until the new observations establish them; if confirmed, evaluate
individual side-effect-free predicate interception with the same gate.
Keep phase/sleep, anti-cheese, explicit invulnerability, health caps and
native event/animation semantics intact. No gameplay bypass in this build.

Live test after successful CI: restore LM cooldown=true, use integration.7,
repeat Evil Tachi, Kusabimaru and netherite sword two or three times each
in survival on level ground, using the same LM JAR. Send latest.log;
look for EFPI EXEC NATIVE RETURN sequences correlated to EXEC DAMAGE
PRE_EVENT_REJECTED. Verify no player damage and ordinary combat unchanged.
If optional probes do not fire, classify as missing instrumentation rather
than a negative result. Sound/particle work is deferred until after damage.

Local finite verification: inspected RETURN opcode offsets matched all eleven
probe sites; source/target identity, no active native call, nested native call,
cleanup and original result/exception were checked with ten assertions using
isolated Java stubs. This does not prove Mixin application or actual game
compatibility; full Forge/NeoForge CI and live validation remain necessary.


### DAMAGE.3 — integration.7 live rejection attribution

CI 50571356489: Forge, NeoForge and Windows bootstrap all successful.
User-supplied latest(6).log identifies Forge integration.7 and 12 confirmed
execution tasks on Paladin, 31 observed strikes, 29 accepted with HP loss,
two PRE_EVENT_REJECTED. All 31 have native return-site evidence.

| Execution | Tasks | Observed | Accepted | Rejected |
| --- | ---: | ---: | ---: | ---: |
| Evil Tachi | 4 | 12 | 12 | 0 |
| Kusabimaru | 5 | 10 | 10 | 0 |
| Netherite sword | 3 | 9 | 7 | 2 |

Both rejected hits: light_greatsword_execute phase 1, task 1264263087
tick 2572 and task 846847215 tick 3460. Each returns false at
LM_PALADIN_HURT ordinal 3, with no superclass return or incoming event and
no HP/absorption change. This is the native parry branch (audited LM
2.2.4 bytecode offset 210), not an EF/CE guard or vanilla cooldown.
Each accepted call traverses LM_MONSTER_HURT 1, LM_BOSS_HURT 3 and
LM_PALADIN_HURT 4, all true. No native block (site 2), custom cooldown
(site 1) or combined protected-state rejection (site 0) in this trace.
Four tachi six-tick phase-1 hits succeeded; the effective LM cooldown
configuration for this run is not established by the log. Ask user to
confirm true/false; do not claim integration.7 corrected cooldown (the
build is read-only). Earlier true/false comparison remains separate
evidence. Do not infer the exact cause of older uninstrumented misses.

The audited native parry predicate is canParry(), evaluated before its
side-effecting branch (hasParried, attack state, animation stop and sound).
A narrowly scoped adapter may substitute false for this specific predicate
on an exact authorized confirmed strike before those side effects; do not
undo them afterward. The optional cooldown read substitution and native
parry predicate are the two evidence-backed adapter candidates. Native
block is still a static candidate, not observed here; do not expand policy
by default. Preserve anti-cheese, sleep, phase, caps, adaptive HP and native
damage lifecycle. Generic authorization, outcome and safety semantics
belong in common; no LM class references in common. Behavioral adapter
requires structural compatibility verification independent of misleading
mod metadata. No gameplay code changed in this checkpoint.

Residual effect observations: protection marker counts native motion 12,
independent velocity 13 (both sides), attack particles 10, damage 7,
projectile 2; these are not total intercepted actions. Sound/particle
generalization remains deferred.


### Follow-up configuration confirmation

User confirmed latest(6).log was recorded after restoring the LM cooldown
setting to true. Therefore the four six-tick phase-1 successes with the
setting enabled are direct counterevidence to a deterministic cooldown
explanation. The earlier A/B trace suggests cooldown involvement and static
code proves a possible configured rejection path, but no runtime site 1
rejection has been captured. Do not attribute older uninstrumented rejects
exclusively to cooldown or claim configuration changed gameplay in
integration.7. Native parry (site 3) is the confirmed runtime obstruction.
Prioritize that adapter; cooldown interception remains an optional candidate
requiring direct site-1 evidence before introduction. No further user test
needed for common boundary development.

## integration.8 — DAMAGE.4 common defense authorization

Baseline 261beebafb36670d20f0a5f6c3255c6cf6ad97a7. No behavioral adapter yet.

- Add portable pre-event policy with narrowly named ATTACK_COOLDOWN and
  COMBAT_PARRY capabilities. The common tracker requires matching victim
  object and source object, exact executor at the wrapped native call,
  top-level observation, one invocation at depth one, nonambiguous context,
  positive finite requested amount and no incoming/damage/commit evidence.
- Revalidate exact live task identity, source and animation through existing
  confirmedDamageTask at decision time; additionally require live executor
  and server thread. Probe failure denies, never forces original outcome.
- Unconfirmed root attack uses a reusable sentinel during its synchronous
  call. Nested observations are marked and never authorize; unmatched
  native calls suspend the outer frame and mark it ambiguous. Restore
  previous scope in finally. No per-idle-tick work; the additional sentinel
  bookkeeping occurs only at observed actual attack calls.
- This is necessary but not sufficient permission: a future adapter must
  prove the audited predicate/class structure and direct nonrecursive
  native origin independently. A custom direct recursive hurt call that
  bypasses the observed Player.attack boundary is not detected by this
  tracker alone. Do not consume permission from a broad entity hook.
- No call to permitsNativeDefenseBypass from gameplay in this commit;
  no damage, tag, config, entity state, protocol or saved data changes.
  Shared source for both loaders. Unit tests for defense types, nested,
  count/depth, event/commit and invalid amount. CI/live adapter validation
  remains separate. EFFECT.2/3 unchanged.

Local finite verification with isolated Java 17-language stubs: 41 scope/result
assertions (identity, nested/unconfirmed/unrelated calls, mutable task identity,
server thread, invalid amount, event gate and exception unwind), 10 previous
native-return scope assertions, and four portable test methods / 16 assertions
all passed. The stubs are not a Minecraft/Mixin run; official CI remains pending.


### DAMAGE.4 CI correction

Initial CI 50572396195 Forge succeeded; NeoForge failed because its explicit
source include list omitted ExecutionDefenseAuthorization.java. Commit
5ca06c960d838ee0319466ba5d5b8c2250d2f838 adds the shared class AND its test
to NeoForge. Corrected CI 50572679263: all three jobs successful.

## integration.9 — DAMAGE.5 optional native parry adapter

Baseline 5ca06c960d838ee0319466ba5d5b8c2250d2f838.
LM 2.2.4 inspection: PossessedPaladinEntity and TheObliteratorEntity both
have a side-effect-free canParry() predicate at one particular hurt call
site, followed by combat-state/sound side effects and false native return.
The Obliterator path is statically audited, not yet live validated.
NewPossessedPaladin has two canParry calls and a different reduction/state
path; HauntedKnight and FLivingArmor have separate nonboss native states;
Cloud_GolemEntity has no matching canParry rejection. Do not broadly
suppress these. Preserve the independently checked isParrying, canArmBlock,
phase transition, anti-cheese, sleep, cooldown, HP and other guards. No
cooldown bypass included; evidence of actual site-1 failure is still needed.

- Common ExecutionNativeDefenseAdapter, Decision and Origin reusable across
  audited mods and defense types; no LM class references in common. Exact
  D4 authorization precedes compatibility and origin probes; failure
  preserves original predicate. False native predicate is unchanged and
  no probe is run. Actual true->false substitution only at one audited
  combat parry check, before state changes; no replay, no health/tag writes.
- Optional Forge @Pseudo ModifyExpressionValue hooks on the exact canParry
  invocation in hurt for the two audited boss classes. No cancellation
  or suppression elsewhere. NeoForge has the same shared boundary/tests
  but no unverified LM integration. Both loader builds label integration.9.
- One shared LM adapter checks the exact runtime class and two LM superclass
  names and bounded SHA-256 of all three raw class resources, cached by ClassValue. Known class
  digests pinned to the supplied 2.2.4 JAR; subclasses and unknown/missing
  class bytes fail closed (metadata says only 1.20.1). No optional LM Java
  dependency. An absent target or absent invocation is optional (require=0).
  Raw fingerprint does not prove arbitrary other mixins leave transformed
  code unchanged; exact call-site and conservative origin proof add
  constraints, but arbitrary hostile/rewritten runtime code is not covered.
- Direct origin proof requires the exact injected victim handler followed
  immediately by its hurt frame, then known Player/MixinExtras bridge frames
  ending at ExecutionDamageTracker.nativeHurt. Repeated victim hurt,
  foreign callback, truncated/unknown bridge or missing proof preserves
  defense. Runtime bridge frame names are not yet live certified; bounded frame diagnostics
  on UNPROVEN_ORIGIN support verification without weakening the proof.
- EFPI EXEC NATIVE DEFENSE logs decision (BYPASSED, INCOMPATIBLE,
  UNPROVEN_ORIGIN, NOT_AUTHORIZED, PROBE_FAILED) for actual true predicate
  on observed native strike; compare with existing return-site and actual
  HP evidence. If exact transformed mapping or resource is inaccessible,
  this candidate will fail closed; investigate logs, do not weaken gates
  indiscriminately.
- Tests: positive proof, original false, unauthorized, mismatch, unknown
  origin, recursive/foreign calls, probe exceptions. Both loader allowlists
  include new common classes and tests. Live tests on the supplied LM JAR:
  netherite sword (previous rejection); repeat Evil Tachi and Kusabimaru;
  optional Obliterator if practical; normal combat parry before/after,
  no-LM startup and later unknown builds fail closed. Audio/particles
  remain separate.

Local finite verification: 5 new portable test methods / 21 assertions,
41 DAMAGE.4 scope assertions and 10 DAMAGE.3 scope assertions passed in
isolated Java 17-language stubs. All four pinned class digests match the
supplied LM JAR. Actual Mixin Extras injection, class-resource visibility,
bridge origin and live combat behavior remain for official CI/live testing.


## DAMAGE.6 — integration.9 representative live validation

CI 50573689618 (5af04d0d0eedd350476d33b7b2319a99d0b9af2c) succeeded
on Forge, NeoForge and Windows. latest(7).log records 17 confirmed
Paladin executions and 46 observed hits, all native-accepted with HP loss:
netherite sword 8 tasks / 24 hits, Kusabimaru 5 / 10, Evil Tachi 4 / 12.
Three actual COMBAT_PARRY BYPASSED markers, each paired to the same
task/tick/phase native-accepted HP loss: task 117809486 ticks 3011 phase 0
(375->365) and 3022 phase 1 (365->360); task 685006361 tick 3977 phase 2
(388->384). Zero observed native rejections. This proves the Forge adapter
authorization, resource compatibility and direct origin checks on this
representative LM JAR, not universal damage guarantee or every runtime.
Normal native parry outside execution, no-LM runtime startup, unknown
version and NeoForge actual game checks are still unobserved. No new
gameplay code at this checkpoint.

Obliterator: user reports posture not managed. Live trace
legendary_monsters:the_obliterator provider=MISSING tracked=false
enabled=false; native isMultipartEntity declared by TheObliteratorEntity,
getParts declared by verified More Hitboxes MobMixin, marker not
implemented. AutomaticPatchSafety conservatively vetoes custom multipart
contract except exact verified pair of shared Mob bridge methods. The
audited LM JAR's Obliterator isMultipartEntity body is constant false
(iconst_0; ireturn), but the jar also contains TheObliteratorPart and
tickPart; the generic structural safety gate is deliberately conservative.
Thus the existing parry adapter is not a posture admission fix and cannot
be exercised through EFPI-managed guard break for this target in this
environment. No broad exception or blacklist change. Separate admission
investigation should prove the independent part lifecycle and retarget
safety before allowing even an audited exception. Do not classify this as
a parry adapter failure. Sound/particle generalization remains separate.


## CAT.DAMAGE.3a / EFFECT.2a — diagnostic-only extension

User live Forge report: Ignis damage/effects appeared normal; Hippocamtus
was not posture-managed. latest(8).log: Scylla 12 tasks, 32 native strikes,
28 HP_APPLIED, three PRE_EVENT_REJECTED across two tasks, one accepted
terminal hit with zero HP and unresolved commit attribution. Ignis 13 tasks,
34 strikes, 33 HP_APPLIED and one accepted terminal hit; no native denial.
No Ignis or Hippocamtus adapter, no admission changes.

Optional Scylla return probes (both loader configs, no cancellation) record
six ordinal sites. Audited class resource SHA-256 labels:
- CAT_SCYLLA_331_HURT: b3f6ab7f051a8f8a8772177d59678e956d9098fd747e2091172f02bf115bd72b
- CAT_SCYLLA_333_HURT: 19586f14c26adf078b0312a05133c2999cdbccd82f449521e36d7bace89f0b48

For these exact artifacts, ordinal 0 = accumulated parry,
1 = chance/cooldown parry, 2 = attack-state 19 parry window, 3 =
attack states 21/22, 4 = sleep, 5 = parent result. Unknown bytes are
labeled UNVERIFIED; ordinal alone never authorizes a bypass.

Generic EFPI EXEC EFFECT lines observe victim tick, exact nonnested native
hurt, or client event dispatch during the existing execution protection
lease/grant. Fields include side, target ID/UUID, gameTime, candidate scope,
channel, effect registry ID (or entity event byte), existing particle/spawn
filter disposition, subject/owner relationship and bounded stack origin.
Entity/Level sound and broadcast/client packet event hooks are observational,
optional; no new sounds, particles, event or spawn cancellations.
A scope is correlation, not proof that an effect is an attack. PASSED means
the existing EFPI source filter did not cancel this call, not guaranteed
render/network success. Client task identity is unlinked: correlate UUID,
side and game time, not the server task hash. Server/client messages may be
related rather than duplicate; sound overloads can record a single downstream
action at multiple boundaries.

Sampling once per scope/channel/effect/disposition/relation per game tick,
up to 256 samples and 48 unique traces per execution/grant; LIMIT means
coverage is truncated. The first path of a repeated same-key tick may hide
other paths. Diagnostics enabled by default for test builds; JVM property
-Defpi.executionEffectDiagnostics=false disables effect tracing (not damage
return probes or existing protections). No global sound/particle filters,
no suppression policy expansion. Renderer-only trails, asynchronous effects,
unobserved overloads and missing optional hooks are not guaranteed captured.
Official CI and live logs must establish actual hooks and origins before
any Scylla bypass or universal suppression policy.


## DAMAGE.7 — Cataclysm evidence review and bounded implementation closure

Reviewed integration.9 diagnostics (baseline 8c3d475a4be4ebc34882445a01492c57830e2e10).
CI 50578533032 completed successfully: Forge 1.20.1 build/tests/JAR checks,
NeoForge 1.21.1 build/tests/JAR checks and cross-loader report checks, and
Windows Gradle bootstrap. This is build/test evidence, not NeoForge gameplay
certification.

- Scylla, latest(9).log: 12 confirmed tasks, 34 observed native strikes,
  32 HP_APPLIED, one native-accepted terminal hit (HP 0, unresolved commit
  attribution), one PRE_EVENT_REJECTED. Task 1779877542: phase 0 succeeds
  at victim tick 665, native state event -21 observed at 674; phase 1
  rejected at 719, CAT_SCYLLA_331_HURT site 3 (state 21/22 protection);
  phase 2 succeeds at 741. No observed rejection at the audited combat
  parry sites in this run. The three earlier denials in latest(8).log
  lack exact return-site attribution. Preserve phase transitions, sleep,
  range, caps and other native guards; no Scylla adapter proposed.
- Maledictus, latest(10).log: 19 confirmed tasks / 52 observed native
  strikes, 49 HP_APPLIED and three native-accepted terminal hits (HP 0,
  unresolved commit attribution), zero PRE_EVENT_REJECTED. Three
  UNCONFIRMED_STRIKE messages for Maledictus outside this confirmed strike
  population coincide with another target's zombie execution; they are
  not evidence of native rejection. Native grab-state protection (31/32/33)
  is not bypassed. No Maledictus adapter proposed.
- Ignis, latest(10).log: 13 confirmed tasks / 34 observed native strikes,
  31 HP_APPLIED, one native-accepted terminal hit (HP 0, unresolved commit
  attribution), two PRE_EVENT_REJECTED within task 262569799, target 5987.
  The exact first hit at tick 1075 reduces HP 315.1895 -> 299.4295.
  Audited Ignis base maximum HP 450, phase 0 -> 1 threshold 2/3 (300
  at base HP). Native PHASE_2 animation duration 68 ticks; its dedicated
  FLAME_BURST call at animation tick 29 has original Forge aiStep
  bytecode invocation offset 1652. The observed matching scoped sound
  at victim tick 1156 has the exact m_8107_@1652 stack frame. Inferred
  animation start around tick 1127; rejected strikes at victim ticks
  1129 and 1151 fall in that transition. Forge hurt rejects PHASE_2,
  PHASE_3 or STRIKE before calling the parent (unless bypass-invulnerability
  damage tag); NeoForge 3.33 has the corresponding predicate at the same
  original hurt bytecode offsets 455..478. This is strong indirect
  attribution to PHASE_2, not a direct hurt return-site or runtime state
  observation, and does not exclude other coincident guards. No sound
  suppression or new Ignis adapter is justified by this evidence.
  Audited Ignis class SHA-256 (Forge 3.31):
  05610f408cca7122081676d133d3f8fbf6ab05109decc17543c8c908e5e7096d;
  NeoForge 3.33:
  a542b3225da64f0a1f34d93cf8f3b86d0fe06e504efd205f6970408bb356cab4.
  Preserve the native phase transition.

Decision: bounded DAMAGE implementation is complete for the currently
demonstrated combat-parry incompatibility (LM Paladin 2.2.4 on Forge,
DAMAGE.5/6). No new Cataclysm defense adapter, global invulnerability
tag, raw HP write, retry, or phase-state change. Confirmed execution
damage uses the normal damage pipeline; intended boss protection and
unknown defenses remain authoritative. This is explicitly not a guarantee
of every animation strike against all mobs or versions.

Remaining final runtime regression gates: NeoForge representative
execution and protected phase transitions, Forge startup/execution without
LM installed, and native Paladin combat parry outside the protected
execution before/after. Unknown LM versions must retain defenses (static
fingerprint/automated test evidence, not yet live tested); Obliterator
and Hippocamtus admission remain a separate scope. Earlier unclassified
denials are retained as observations; reopen only on evidence of
in-scope combat defense rejecting verified execution strikes. No need
to add optional diagnostic hooks merely to force a zero-denial count.
Formal gameplay closure is pending the applicable runtime gates.

EFFECT carry-forward: latest(10).log records independent victim-tick
Maledictus sounds, after-images, 14 phantom_halberd PASSED samples,
four phantom_arrow PASSED samples and other spawns; Ignis records
strongswing, falling-block and phase transition effects. PASSED means
the existing EFPI filter did not suppress the call, not a count of
unique rendered effects or projectiles; OBSERVED sound samples may
represent multiple overloads. Preserve legitimate phase effects,
death/hurt effects, and CE execution events; attack-only suppression
will be assessed separately. No behavior or test source changes in
this checkpoint.


## EFFECT.2b — source audit and staged suppression proposal (approval pending)

DAMAGE.8 gameplay validation may run independently on integration.9.
No runtime policy, build or test changes are made at this checkpoint.

Read current ExecutionIndependentActions, ExecutionActionOrigin,
ExecutionAttackParticles, ExecutionEffectDiagnostics, the Forge/NeoForge
effect hooks and latest(9/10).log. The present design tracks an exact
protected Mob for the dynamic extent of both server/client entity ticks.
It suppresses only exact listed particle IDs (LM soul_sweep/soul_sweep_red)
and direct standard Projectile spawns with matching owner and entity-class
stack proof. Sound hooks only observe. ExecutionActionOrigin deliberately
rejects non-entity callback/Goal/helper frames; broadening it globally would
also broaden velocity suppression and is not proposed.

Observed Forge scoped samples (not unique spawned/rendered effects):
- Scylla: 32 strongswing entity sound, 22 scylla_swing particle,
  15 storm particle, 28 screen_shake spawn, 7 lightning_storm spawn,
  3 scylla_ceraunus spawn, two each water_spear and lightning_spear,
  one storm_serpent. Existing spark suppression also observed.
- Maledictus: 70 maledictus_mace_swing sounds, 25 phantom_wing_flame
  particles, 15 after_image particles, 14 phantom_halberd and four
  phantom_arrow spawns, 11 screen_shake spawns. Ignis: 50 strongswing
  sounds, 17 cm_falling_block and four screen_shake spawn samples;
  three ignis_fireball samples already blocked. Ambient, step, hurt,
  loot and phase-transition effects occur in the very same victim tick
  scope; scope alone is not evidence of attack semantics.
- Scylla water_spear/lightning_spear have matching standard projectile
  owner in diagnostics but originate in ThunderCloud Goal frames;
  Scylla_Ceraunus has same owner but originates in Scylla_Flying Goal.
  Maledictus phantom_arrow likewise has Goal-origin spawn sites.
  A Goal is not part of the Mob superclass hierarchy and the existing
  strict origin predicate rejects that path. Do not globally allow
  arbitrary Goal methods: Scylla's flying anchor spawn sets anchor UUID
  and controller/hook state before world admission, and later logic
  looks the anchor up. Preventing insertion could break the boss.
  Explicitly exclude this unverified stateful spawn from expansion.
- Forge 3.31 and NeoForge 3.33 class inspection confirms that
  Phantom_Halberd_Entity, Lightning_Storm_Entity and Storm_Serpent_Entity
  extend Entity (not Projectile) and implement their own setCaster/getCaster
  methods. Their damage can be emitted in subsequent ticks. Owner proof
  alone still does not prove an entity is safe to suppress. No blind
  reflective invocation of getCaster/getOwner by method name.
- Paladin 2.2.4 has its own swing/stab/dagger/particle calls from native
  attack update. Existing particle ID rules remain; sound IDs must use
  actual registry spellings and be audited, not guessed from Java names.
  Cataclysm source also demonstrates shared visual IDs used across actions:
  generic smoke/flame, roar, wing flame, screen shake, falling blocks,
  and phase-transition effects need action-level distinction.

Proposed implementation order, subject to user approval:
1. EFFECT.3: shared effect-specific policy (separate from velocity/origin
   behavior), with exact actor lease, level/side, identity, independent
   attack origin and verified attack-only classification as conjunctive
   gates. The rule model is class/registry-data driven where possible,
   no per-Mob gameplay branches. Unknown, missing, ambiguous, foreign,
   nested native hurt, CE/EF/EFPI, client event without proven semantics,
   or expired lease = pass. No unconditional namespace/name/position
   heuristics or post-generation global renderer filters. Add bounded
   dry-run diagnostics with explicit allow/reject/unknown reasons;
   compare existing trace and representative gameplay before enabling
   new decisions. Do not reuse StackWalker on unrelated normal ticks;
   cheap scope/ID checks precede provenance and cached optional adapters.
2. EFFECT.4: source-side sound cancellation first at exact protected
   entity's playSound, using audited sound IDs and independent attack
   origin. Existing Level sound hooks stay observational initially;
   no cancellation of coordinate-only/anonymous sounds. Preserve
   legitimate phase, death, hurt, ambient, footsteps, execution audio.
   Expand particle rule format to support audited call-path classification
   where an ID is shared between attacks and legitimate effects.
   Forge/NeoForge thin hook layers; shared policy/test logic.
3. EFFECT.5: extend only attack-spawn policy. Standard owner API plus
   proven same actor Goal context and approved disposable attack class/
   call-path semantics; retain original direct-projectile behavior.
   Add optional typed, version-checked owner/caster adapter for confirmed
   non-Projectile damage entities, not arbitrary reflection; share adapter
   mechanics across mods and cache validated metadata. Initial candidates
   phantom halberd, lightning storm, storm serpent; first audit lifecycle,
   caller side effects and actual ownership. Stateful Scylla anchor,
   passengers, minion/phase summons, loot, existing projectiles and
   ordinary entity creation are out of scope. No blanket refusal of new
   entities, removal of existing entities, or delayed-damage policy changes.
4. EFFECT.6: screen shake, renderer-only trails, client event effects and
   coordinate-only paths remain explicit follow-up; only add suppression
   when attack-specific origin is demonstrated. Do not cancel event
   packets wholesale (could break boss state/animation synchronization).
5. EFFECT.7: automated and live regression on both loaders, compare normal
   combat vs protected execution; preserve executor/victim damage and
   CE/EF effects, health/phase transitions, animation, ambient/death,
   legitimate summon and stateful anchor lifecycle. Negative tests:
   another nearby mob, wrong owner, nested callbacks, unrecognized
   version or rule, no optional mods, after lease, exception cleanup.
   Finite samples are evidence, not a guarantee of all external mods.

No new live test required before approval of this proposal. Preserve
DAMAGE decisions and its separate final regression gates.


## EFFECT.3 — shadow-only shared policy (approved)

Integration.10 adds a pure shared policy and a bounded bundled candidate
rule loader. Exact channel/registry ID, actor class, cached raw-class
SHA-256, method and original invocation bytecode index are required.
Exact owner/emitter and direct own-entity call chain to tick dispatch
gate candidates; no authority to cancel. Explicit outcomes include
OUTSIDE_PROTECTED_TICK, UNPROVEN_OWNER, UNSUPPORTED_CHANNEL,
UNCLASSIFIED_EFFECT, UNVERIFIED_VERSION, UNPROVEN_ORIGIN,
UNCLASSIFIED_SITE and WOULD_SUPPRESS. Existing diagnostic samples gain
a shadow field; the existing disposition remains unchanged. Tick owner
was validated on entry, and diagnostics read (do not refresh/release)
the existing lease. A read-only damage-tracker probe rejects even
nested/unconfirmed damage invocation scopes. Diagnostic failures retain
gameplay; no new stack walks outside the existing bounded sampling.
Exact rule parsing rejects malformed/duplicate rules and caps resource
size and row count. No optional mod dependencies or reflective access.

Initial candidate data (not cancellation rules): Scylla direct swing
calls for states 1/2/3/4 (five sites each Forge 3.31/NeoForge 3.33);
Maledictus direct mace windups for states 1 and 9 (two sites each).
All 14 rules use audited class bytes and original invocation offsets;
unknown class bytes or transformed offsets pass rather than guessing.
Raw class fingerprints cannot establish arbitrary runtime transformations
are equivalent. No seed particle/spawn rules; the existing LM particle
and direct projectile suppression is unchanged. Level sound, Goal/helper
origin, client event, phases and ambiguous/nonstandard owners are not
promoted at this checkpoint. Diagnostics do not guarantee object-identity
of arbitrary nested callbacks or a live transformed call-site match.
Before gameplay cancellation, verify actual shadow outcomes and provenance.

Local finite validation: five portable test methods executed on Java 21
with Java 17 source/target and isolated JUnit stubs. Tests cover direct
paths, scope/owner, unknown version and IDs, alternate site, foreign/Goal
callbacks, incomplete stacks, malformed/duplicate rule parsing and
bundled resource size. Both loader builds include the new common classes,
resources and test; full CI and actual runtime mapping verification
remain pending. No changes to DAMAGE behavior or existing cancellation
hooks. Existing integration.9 remains appropriate for ongoing DAMAGE.8.


## CONTROL.1 — managed combat-control lifecycle design (approved investigation)

Baseline f61cd62706dcf62ba3acefae5fe888e6a1f42d48 (integration.10).
CI 50595009882 passed Forge, NeoForge and Windows jobs. No gameplay
code changes at this design checkpoint.

### Live evidence requiring scope revision

Forge 47.4.28 / Epic Fight 20.15.4 / Cataclysm 3.31 / LM 2.2.4,
latest(20261220-084636).log: 42 confirmed executions, 122 native strikes,
115 accepted and 7 pre-event rejected. Scylla 14/40 (2 rejected),
Maledictus 10/30 (3), Ignis 12/36 (2), Paladin 6/16 (0).
- Scylla task 571037856 tick 2233: audited site 3, state 22; preserve
  phase immunity. Task 596576144 tick 2892: audited site 0
  (accumulated parry), native event 11, unchanged HP; later hits
  accepted. Reopens the narrow combat-defense compatibility issue;
  do not bypass phase/sleep or entire hurt method. Evaluate the
  CanParryState branch (site 0/1) separately from state-19 window
  (site 2) under existing exact strike authorization in DAMAGE.9.
- Maledictus task 466938199: state event -31 at 2965 before first
  rejected strike at 2977; -32 at 3027 before second rejected strike
  at 3031; third rejected at 3053, -33 at 3096. HP 14.348705
  unchanged for all three. User observed a grab after guard break and
  execution. The inspected native Grab method sets grab=true upon
  successful hurt, may dismount the target from another vehicle, then
  starts riding the boss and sends camera update. Goal stop transitions
  grab into state 31; hurt rejects states 31/32/33. Evidence establishes
  overlap; exact contact timing/return value relative to protection
  is not proven. Direct mount-cancellation alone is unsafe because
  flags and camera calls can run independently of boarding success.
  Prefer preventing new hostile contact before a successful native
  hit/side-effect sequence, not blanket invulnerability bypass,
  forced dismount, state reset or phase/Goal cancellation.
- Ignis tasks 2021289855 and 2069307718: native rejection coincides
  with threshold crossing and PHASE_2/PHASE_3 flame-burst call
  sites 1652/1844 respectively. Strong indirect evidence; preserve phase
  immunity. No new Ignis adapter justified.
- Paladin all 16 native hits accepted with sampled HP decrease, including
  one explicit COMBAT_PARRY BYPASSED (task 1019829580 tick 674,
  344->340). All 16 committedLoss=0/UNRESOLVED: direct per-strike health
  commit attribution remains unresolved even though native acceptance/HP
  decrease are observed. User switched to creative between executions;
  inter-task HP recovery is expected to be possible and must not be
  counted as rejected execution damage. Do not infer cause of per-strike
  attribution discrepancy from between-task mode changes. Keep normal
  outside-execution parry, no-LM startup and NeoForge live gates open.
- EFFECT.3 shadow: 50 Scylla direct strongswing candidates (25 server,
  25 client, not 50 independent sound events). Maledictus 42
  UNCLASSIFIED_SITE samples at 2469/2523/2588/2642/2943/2996,
  none at the exact initial seed sites. Other unknown effects correctly
  remain unclassified; actual suppression not yet enabled.
  Existing integration.10 log can be used for both DAMAGE and EFFECT
  evidence; formal DAMAGE closure is reopened/pending.

### Lifecycle and authority design

Current common ExecutionVictimProtection acquires a victim/executor pair
only after an adopted ExecutionTask confirmation; release clears a
per-victim client grant. PostureEngine.breakPosture independently confirms
BROKEN after successful native NEUTRALIZE, ownsActiveGuardBreak is a
read-only ownership query, and tickLocked/NeutralizeWatchdog controls
existing guard-break ownership. Both loader hosts currently observe
GUARD_BREAK_CONFIRMED but do not grant outgoing suppression. Both
ExecutionTaskStartMixin wrappers confirm the protection before invoking
the Posture engine execution callback. Thus the ordinary guard-break
interval has no protection lease, and a naive two-map/tick-only extension
would risk handoff gaps or stale suppression.

Proposed implementation (CONTROL.2/3):
- A single shared controlled-victim registry with distinct GUARD_BREAK
  and EXECUTION ownership variants (existing ExecutionVictimProtection
  facade retained for hook/API compatibility). Common subject identity,
  level/server-thread validation, trace and visual grant; only execution
  has executor/task inverse mapping and its existing ExecutionVictimWindow.
  No second independent registry/lifetime authority and no inference
  from HUD broken flag, native stun alone, mere UUID or any arbitrary clip.
- GUARD_BREAK acquisition explicitly from the successful PostureEngine
  commit, synchronously after state.confirmBreak() with read-only
  native playback/eligibility revalidation, before returning control to
  combat. Introduce explicit lifecycle callback on PostureHost (both
  hosts), not reuse observational coverage callback as authority.
  Track exact entity object and an opaque per-break token/generation,
  level, distinct neutralize playback evidence. Use existing engine
  owner/watchdog transitions; avoid a duplicate advancing watchdog.
  End on engine recovery/forget, playback replaced/ended, invalid owner,
  removal/death/level change, or defensive one-way finite expiry.
  Read-only ownership check at attack time; no ordinary per-entity
  allocation/stack walk, no native animation repair during queries.
  A new same-name independent clip cannot revive an expired grant.
  CONTROL.2 must inspect playback identity/link continuity and specify
  a finite ceiling derived from existing watchdog/valid clip bounds
  before changing behavior. Unknown/stalled state fails open.
- EXECUTION acquisition from existing verified synchronous adopted CE
  callback; assassination/forced execution can enter directly without a
  prior break. CONTROL.3 must keep the existing start success contract,
  atomically upgrade exact victim grant without false/true client packets
  or two independent active states. Existing start wrapper must provide
  bounded same-thread exact-task handoff only if a valid guard-break
  grant exists before entry; validate task target/registration and do
  not adopt on entry. If native start fails, revalidate the prior break;
  preserve it only if still owned, otherwise release; no revived old
  lease or grants for UUID-only/external execution. Do not use the render
  grant retained for unknown independent playback as combat authority.
  Preserve original execution tail matching and timeout, inverse map and
  executor uniqueness. Old release callback must not revoke a replacement.
- Reuse current ordered entity ID+UUID visual grant / 10-tick heartbeat
  / 2s fail-open TTL in initial implementation; no protocol break. For
  a continuous handoff publish active without a transient removal;
  server diagnostic phase/token separated, client unlinked trace may
  span the handoff within its existing budget. Never derive server
  control from a client packet, client mode, HUD, or client animation.
  Clear on leave/level change; player PvP targets remain excluded.
- Shared outgoing damage, native movement, standard attack Goals,
  scoped projectile/particle and future effect policy consume a single
  active-controlled-victim predicate. Only exact attributed controlled
  attacker is suppressed; other mobs, environmental damage, incoming
  player attacks, self damage and unrelated projectiles remain unchanged.
  Preserve existing scope/owner/Goal/phase safety constraints. Existing
  execution-damage behavior and exact strike adapter authorization remain
  separate from this control capability. A guard break never grants
  execution multipliers, raw HP writes, tag bypass or blanket defense
  suppression. Review tag-only outgoing exemption for new GUARD_BREAK
  kind separately; do not broaden it or rewrite DAMAGE semantics.
- Need specific grab/contact safety verification: damage event cancellation
  is not evidence that arbitrary hurt overrides return false or skip
  independent side effects. Inspect earliest actual attributed attack
  return path and diagnose contact/boarding requests scoped to the actor,
  without unconditional cancel of Entity.startRiding or forced release.
  Existing completed rides, boss phase/anchor/summon and camera state
  cannot be undone blindly. If a grab was already committed before
  acquisition, preserve its owned lifecycle; consider verified
  conflict/eligibility deferral separately rather than claiming
  retroactive protection. Validate before authorizing any optional
  grab adapter. Existing projectiles follow attributed outgoing damage
  policy while control is active, not wholesale deletion or permanent
  tagging. Post-release delayed attacks need their own audited policy.

### Gates and ordering

CONTROL.2 (guard-break protection) and CONTROL.3 (atomic handoff) share
portable lifecycle policy/tests, thin loader hooks. During CONTROL.2
development do not publish a partial behavior change with a known handoff
gap; integrate/test together before game artifacts. Then DAMAGE.9
reopens Scylla parry and investigates Maledictus overlap/commit diagnostics;
resume EFFECT.4a/4b after the common control boundary and damage source
separation are verified. No broad boss-specific hardcoded state writes.
Independent CI and representative gameplay on both loaders.

Required regression matrix:
- Break success without executing; native attack begins before break,
  subsequent contact blocked, ordinary incoming damage still valid;
  rejected/pending/unowned/external break never acquires; no passive
  control during RECOVERING/NORMAL; no PvP behavior change.
- Break -> confirmed normal execution, no gap or stale release packet;
  failed start before/after playback replacement, nested callback,
  different victim/task, repeated guard break, assassination, forced
  execution, another mod's execution without EFPI adoption.
- Stale watchdog, looping/replaced clip, finite deadline, death/removal,
  dimension transfer, entity ID reuse, disconnect, old generation
  release; no ordinary overhead beyond empty-registry check; no
  destructive AI or phase mutation.
- Maledictus attack start before break vs already successful grab:
  damage, passenger/camera, native grab phase and natural recovery;
  normal outside control preserved. No claim that mount cancellation
  alone is sufficient. Scylla native parry vs phase transition tests,
  Paladin strike/native defense evidence with per-task HP observation
  and normal out-of-control combat. Existing execution diagnostics
  continue to distinguish HP delta from authoritative commit.
- Existing CE/EF sounds/particles, legitimate phase/hurt/death/loot,
  unrelated mob effects, no LM/Cataclysm installations, both loaders'
  CI and actual live grant/identity/transition checks.

CONTROL.1 design complete; no source/test or packet revisions yet.


### CONTROL.2 / CONTROL.3 implementation — integration.11

- The shared Posture engine emits explicit confirmation/release callbacks for its
  own successful guard-break generation (the unique existing watchdog object).
  Eligibility/coverage/HUD alone cannot acquire a combat lease. Recovery,
  forgetting, death, excluded targets, expired or replaced playback release
  ownership; independent render grants do not confer combat control.
- The existing server victim registry now holds either GUARD_BREAK or EXECUTION
  (not parallel authorities); existing goal, motion, damage, projectile and
  known-effect gates use the same active query. The guard lease uses the exact
  animation player, exact real clip and a playback assignment epoch observed by
  both loaders at Epic Fight AnimationPlayer.setPlayAnimation. The observed
  ServerAnimator link-to-real transition is one assignment; other assignments,
  including same-name restarts, invalidate the lease. The original Posture
  watchdog alone advances its counters. Combat control has an independent
  non-renewable 600-tick ceiling (existing abnormal watchdog budget), which
  deliberately fails safe for unusually long or unobservable custom playback.
- CE registration is wrapped before native insertion. Only a previously valid
  guard lease, the same thread, exact target/task, newly observed map entry and
  still-live native task can bridge start callbacks. The prior lease is
  revalidated on failed/exceptional registration. Successful confirmation
  replaces the same victim's entry without a false client packet; release of an
  old guard generation cannot revoke the replacement. Different-victim
  executor uniqueness and the existing execution-tail bounds remain.
- Player.hurt HEAD now returns false for the existing attributed outgoing
  attack gate before native player harm processing, on both loaders. This is
  intended also to stop grabs contingent on a successful hurt return, not to
  reset mount state, camera, goal state or boss phases. Loader damage events
  remain the fallback for other targets. Custom attacks bypassing the standard
  hurt route, or grabs with independent side effects, are not guaranteed.
- Guard control has no CE damage-tag exemption; existing execution exemption
  behavior and exact incoming strike authorization/defense adapters remain
  separate and unchanged. No new mod-specific effect cancellation or damage
  bypass, no network change, no PvP control, no blanket AI disable.
- Existing client heartbeat/TTL and bounded effect diagnostics are reused.
  GUARD_BREAK server trace IDs use GB- prefix; GUARD_BREAK_START,
  GUARD_BREAK_TO_EXECUTION, GUARD_BREAK_END and NOT_GRANTED distinguish grants;
  client trace may intentionally span the uninterrupted handoff. Effects
  emitted without proven owner/scope remain untouched.
- Local portable Java harness: 88 tests passed (shared Posture, PvP, ray policy,
  guard lifetime, and registration observation; local assertion shim).
  This is not a Minecraft runtime test or a substitute for loader CI.
  Required runtime follow-up: both loader builds, ordinary guard-only phases,
  guard-to-execution, independent/rejected starts, normal damage after recovery,
  direct assassination, Maledictus grab timing, Scylla/Paladin, and mod-absent
  regression. Unknown sound/particle rules remain shadow-only; DAMAGE.9 and
  EFFECT.4 require follow-up after control validation.


### DAMAGE.9 — narrow Scylla combat-parry adapter

Baseline CONTROL.2/3 commit 1f5339e; CI 50605627335 passed. The original
Forge 3.31 and NeoForge 3.33 Scylla hurt bytecode has identical
decision offsets through the combat parry, phase and sleep gates.
Sites 0/1 are controlled by CanParryState; site 2 is state 19 with
1 < attackTicks < 11. Both loader optional mixins use the existing
shared native-defense authorization and direct native-hurt origin check,
with exact audited class fingerprint. The state-19 adapter substitutes
only the first attackTicks comparison operand when within that window;
no field, attack state, HP, damage tag or phase/sleep immunity is changed.
The previous site-0 observation justifies the adapter; site-2 semantics
are independently statically proven but not yet reproduced live.
Unknown version, unrelated strike, nested invocation, missing adapter
and ordinary parry preserve native decisions. Maledictus grab immunity
and Ignis phase immunity remain native. Maledictus new grab contact is
addressed by CONTROL.3; an already established grab is not reset.
Paladin native acceptance remains as previously observed; exact health
commit attribution is not claimed resolved.

### EFFECT.4 / EFFECT.5 — audited source-side attack effects

The previously shadow-only exact rule model is now consumed by the
live, separately authorized effect gate. It requires a still-current
controlled Mob tick and no nested damage or client-event scope, exact
registry ID/type and actor, raw class SHA-256, direct own-class origin
and exact invocation BCI, including contiguous exact same-actor caller
sites for helper methods. Unknown/foreign/missing/oversized/ambiguous
rules and origin mismatches leave gameplay native. No StackWalker
for unrelated unprotected effects or absent rule IDs. Diagnostics do not
authorize or limit cancellation; the old diagnostic field is retained
for comparison and actual blocked disposition is recorded separately.

147 data rules classified for the audited versions: Scylla/Maledictus
Cataclysm 3.31/3.33; Possessed Paladin LM 2.2.4 Forge. Scylla swing
sound and particle, spin storm, Maledictus direct mace/axe sounds,
attack afterimage/impact ring/dust/wing flame and Paladin exact attack
sound sites. All 147 origin and caller offsets were compared against
the actual javap dump of the exact original classes; no mismatches.
Unobserved but source-proven entries are not equivalent to a live test.

New non-Projectile admission gate: only audited Lightning_Storm_Entity
and Phantom_Halberd_Entity versions, matching level and owner, and
the rule-proven direct attack helper chain. Cached, exact class and
field/type read-only owner access avoids arbitrary getCaster reflection
and its potential lazy mutation. Their audited insertion discards the
native boolean return; the actor holds no persistent controller reference
from these calls. No entity removal, damage replay or phase mutation.
Retain previous standard projectile and LM particle gates independently.
Goal-origin projectiles, Storm Serpent, stateful anchor, phase summons,
loot, screen-shake, renderer-only trails, coordinate-only sounds, unknown
particle sites and independent client event packets remain unmodified;
these are not automatically safe to suppress. No blanket entity or
packet cancellation. EFFECT.6 remains bounded by provenance, not a
guarantee of universal effect coverage.

### Cumulative verification

Integration.12 includes all CONTROL/DAMAGE/EFFECT changes. Portable
local harness (actual common pure classes with assertion shim): 98/98
tests passed, including guard lifecycle, task registration, ray/PvP,
native-defense decision, exact effect rule parsing and helper paths.
This is not an actual loader build or runtime test. Full CI and
cumulative Forge/NeoForge gameplay verification are required. Prioritize
Maledictus grab after break, Scylla combat parry vs phase/sleep, Paladin
normal parry and sound, Scylla/Maledictus attack spawns and visuals,
guard-only/transition/after-recovery damage, direct assassination,
unrelated actors, no optional mods and previous Iron Golem/Ignis
regression. Preserve case logs before deciding further adapters.

### EFFECT.2a–c — registered goal origin and residual attack sites

Integration.12 cumulative Forge observation (31 target executions, 1 extra
zombie; 1113 effect diagnostic records) showed custom goal projectiles and
attack sounds still passing. A decision must still fail open on unknown
provenance; attack names, goal flags, proximity and ownership alone are not
authorization. Preserve phase/controller goals and all goal lifecycle logic.

The shared goal selector now supplies an exception-safe synchronous scope of
the actual registered WrappedGoal's Goal and selector frame, invalidated by
nested unrelated dispatch. Only the current protected victim tick may use
it. The exact class fingerprint, effect channel/ID, terminal invocation BCI,
and direct Goal.tick -> WrappedGoal.tick dispatch are required; no arbitrary
callback, helper, unknown version, ownerless spawn or coordinate sound
qualifies. Native hurt and client event scopes remain excluded. Native
standard goals and existing audited direct mob/adapter paths are unchanged.
The goal path shares the same rules resource and decision with diagnostics,
including the observed goal class in logs. Client-only Goal execution is not
assumed. Goals remain running, with no stop/reset/phase mutation.

90 supplemental audited rows (237 cumulative): Cataclysm Forge 3.31 and
NeoForge 3.33 Goal ThunderCloud water/lightning spear and Flying Bow phantom
arrow/shot sound; each projectile insertion discards its boolean result and
the runtime standard Projectile owner must exactly match the controlled Mob.
Additional direct attack sound sites for Ignis, Scylla, Maledictus and LM
2.2.4 Paladin; attack particle sites for Scylla (states 5, 9, 26) and
Maledictus (mass effect and Radagon helper caller sites). Scylla phase states
21/22 are explicitly NOT added even when the particle ID matches. Verified
all 90 invocation and caller offsets against original class disassembly,
including both loader versions. No new optional dependency, mixin, public
API, entity removal or arbitrary getCaster reflection.

Unknown goal-owned entities and goal effects remain native unless proven by
audited terminal rules. Screen shake, phase/anchor summons, auxiliary
non-Projectile owners, delayed effects, rendering, packet-level effects and
unclassified client event paths remain for EFFECT.3/4/5; no guarantee of
universal automatic effect suppression. Existing physical/player/damage
control is not touched.

Portable common pure-policy tests: 102/102 passed (4 additional cases for
Goal terminal proof, foreign/unknown/wrong phase/owner/loader, channel gates,
nested exception-safe scope). This is not a Forge/NeoForge build or runtime
test. Integration.13 requires full CI and later cumulative runtime
verification. No additional immediate player-side test required until the
remaining effect stages are ready for combined verification.
Offline replay of all 1113 integration.12 effect lines with original Forge
fingerprints and the recorded caller stack: all 139 previous exact-rule
blocked records still match; 144 formerly passing/observed records become
candidates (118 sounds, 18 particles, 8 projectiles). Replay infers Goal
context from the recorded WrappedGoal stack and approximates hierarchy
membership; it does not prove live scope identity, actual emission count,
or runtime cancellation. Existing legacy particle/projectile gates are
independent of these 139 rules.

### CONTROL.4a / CONTROL.4b — native attack start admission only (integration.14)

The CONTROL.4a review distinguished idle-entry ordinary attacks from
nonzero-state continuations and phase goals. Cataclysm Scylla and Maledictus
and Legendary Monsters Possessed Paladin have ordinary attacks registered as
native Goals. Ignis also starts attacks outside Goal admission; that path is
not changed here.

CONTROL.4b reuses the common registered GoalSelector scope and the existing
Forge/NeoForge WrappedGoal.canUse hook. For an active EFPI guard-break or
execution victim, only a not-running, registered, exact audited native attack
Goal belonging to that same Mob, with a final entry state of 0 and current
native attack state of 0, is rejected before its native canUse executes.
No native eligibility call is made to speculate whether it would succeed.
The independent existing vanilla tick gate remains unchanged.

65 exact actor/version/Goal-chain rules: 13 Scylla and 13 Maledictus classes
per Cataclysm Forge 3.31 / NeoForge 3.33 (52 rows); 13 Paladin classes in
Legendary Monsters 2.2.4 MC 1.20.1. Audited raw SHA-256 of the concrete actor,
state-getter declaring class, and every custom Goal ancestor up to vanilla
Goal; final owner and entry fields validated, and the public native state
getter read without mutation. The NeoForge registration entry arguments were
also verified against disassembly. The resource is optional-mod independent,
cached by class, and missing/unknown/changed/reflectively inaccessible rules
fail open. No native classes linked at compile time. Scylla phase 21/22,
Maledictus continuation and grab states, Paladin phase/awakening and unaudited
goal class $24, nonzero state, and arbitrary unknown goals remain native.

This stage never calls Goal.stop, Goal.start, setAttackState, setNoAi, or
clears native state/attributes. It adds no early termination, tick pause,
phase reset, cooldown reset, or effect-rule changes. Already-started native
attacks and their native continuations may therefore remain in progress at
release. Normal native eligibility resumes as soon as the EFPI lease ends.
Each blocked class is logged once per lease (bounded at 64), with
CUSTOM_GOAL_START_BLOCKED, task, Mob, tick, phase and Goal. This means
eligibility was gated, not that a native attack would necessarily have begun.

Portable cumulative pure-policy tests: 106/106 passed (four new cases);
synthetic Mob/Goal reflection smoke tests passed for exact owner and idle
entry, foreign owner, nonzero entry/current state, unknown class, and altered
ancestor fingerprint. These are not a real Minecraft runtime or loader build.
Full Forge/NeoForge CI and in-game regression/visual verification remain
required. Compare idle-entry break versus break mid-attack, both with and
without execution, release-to-normal attack transition, native phase logic,
and existing player/damage/effect control. Ignis is a negative control for
this new Goal path. Defer any early termination design decision until
integration.14 runtime evidence is reviewed.

### FINAL.1a–e — bounded residual effects and NeoForge build correction (integration.15)

The user accepted integration.14 Forge live quality: new attack-start
admission is sufficient; no attack early termination is required. The
20261220-200622 log has 273 CUSTOM_GOAL_START_BLOCKED records across 21
execution tasks (Paladin 52/4, Scylla 117/9, Maledictus 104/8), representing
all 39 registered Forge goal classes, not 273 actual prevented attacks.
No change to CONTROL.4b, native attack state, phase transitions, damage
protection, early termination or Ignis native animation admission here.

CI run 50615573901: Forge build/tests/JAR and Windows bootstrap passed,
NeoForge compile failed because its explicit common source allowlist
omitted ExecutionGoalStartRules/ExecutionGoalStartPolicy. Register both
and ExecutionGoalStartPolicyTest, plus the new ExecutionVisualSpawnRules.
Both loader versions advance to integration.15.

Reviewed 4054 diagnostic records across integration.10/.12/.13/.14,
with particular attention to .13 and .14 residuals. Added 54 exact attack
rules (291 cumulative): residual Scylla heavy-smash sound, ring and
swing particles; Maledictus ordinary mace/spear/short-roar and ring
sites; Ignis ordinary swing and shield-smash ring; Paladin swing; audited
new attack entities. Exact registry ID, original class fingerprint,
terminal bytecode invocation and (where needed) contiguous same-actor
helper path remain mandatory.

New ownerless transient visual spawn policy is deliberately separate
from owned attack entities and does not authorize arbitrary ownerless
spawns. 54 visual rows: both Cataclysm versions' ScreenShake_Entity
(Scylla 12, Maledictus 4, Ignis 1 per version) and six Ignis
Cm_Falling_Block_Entity ShieldSmashDamage call sites per version, plus
eight LM CameraShakeEntity sites. Each requires the exact spawned class
and actor raw SHA-256, terminal source helper and immediate exact actor
caller, actual protected server tick and same level, same live lease,
no nested hurt/client event and complete native dispatch chain. Helper
class is the exact spawned visual class or exact actor class only.
The two shake helpers construct a local transient entity and discard the
insertion result; audited falling-block class only moves/ages/discards,
does not place/destroy world blocks or apply attack damage. Its audited
ShieldSmashDamage helper constructs the visual locally and discards the
insertion result, then continues the normal attack code. Only the
insertion is suppressed, not the attack helper or block state handling.
No spatial, name-only, global packet, rendering or existing entity filter.

Storm Serpent: audited Forge/NeoForge SummonSnake Goal terminal sites
257/519 construct new attack entities, pass the acting Mob as caster,
discard insertion boolean, and retain no created entity reference.
Soul Pillar: LM exact spawnSoulPillars:159 -> spawnSoulPillar:185 ->
UpdateWithAttack:849/1269/7429 (attack states 3/6/29). Its helper boolean
describes placement, not insertion success; native insertion result is
already discarded. Both use the existing exact class-hash/read-only
LivingEntity caster field adapter; no new arbitrary reflection. Registered
Goal admission now accepts an audited caster in addition to standard
Projectile ownership, only under the existing exact terminal rule
and actual WrappedGoal dispatch. Unknown owner, changed bytes, phase or
unrelated goal still pass.

Scylla phase states 21/22, Paladin unclassified state 25 and other
unconfirmed sites, legitimate sound/particles, anchors, independent
controller/phase spawns, client-only event/render paths and coordinate
sounds remain native. Unknown versions fail open. No broad phase immunity
bypass, native AI resets, animation-start intervention or early stop.
User-approved scope freeze: any further unverified visual paths are
optional future work, reopened only on concrete release-relevant evidence.

Portable common policy harness: 108/108 passed (includes original 106 and
two new visual rule tests; existing Goal tests cover verified caster and
unproven owner). Offline historical replay of 4054 recorded diagnostics
using original Forge class stamps found 380 additional unblocked candidate
records (91 sound, 32 particle, 24 owned spawn, 233 visual spawn), including
39 from integration.14; zero previously matching rules lost. Replay
approximates hierarchy and Goal frames and infers newly supported owner
proof from source, cannot establish actual live caster, identity, grant or
emitted effect count. These results are not a loader build or runtime test.
Both loader CI and representative runtime checks required; follow with
FINAL.2 code audit, FINAL.3 release-blocking fixes only, FINAL.4 cumulative
CI and live regression, FINAL.5 release preparation. No early termination.

### FINAL.1f/g/h — Cloud Golem and Endersent (integration.16)

Approved after integration.15 runtime feedback. Legendary Monsters Forge
2.2.4 only is fingerprinted here; the common machinery and corresponding
Entity teleport hook are shared across Forge and NeoForge. Unknown class
bytes or missing optional mod remain native.

Cloud Golem: five direct attack sound sites and seven particle sites
(including three block-particle paths), two owned
Tornado insertion sites using the existing read-only caster adapter, two
CameraShake sites, five late-owner Cloud insertion sites, and one exact
external ParticleUtils helper site. CloudEntity is a damaging
ThrowableProjectile, not a visual entity. Five observed insertion sites
discard the addFreshEntity result and assign the actor as owner only
after insertion. The late-owner rule list is separate from visual
admission, requires an ownerless Projectile of exact class bytes plus
actor bytes and contiguous updateWithAttack -> tick call sites in the
same protected server tick. No blanket unowned entity admission.
Dust uses a distinct helper rule list and verifies the actual helper
frame's class bytes. Normal cloud particles, damage/hurt sounds,
legitimate phase and other unverified paths remain native.

Endersent: integration.15 log recorded 14 confirmed and finished
light_greatsword executions, 20 native hurt calls (all accepted) versus
42 expected animation strike phases; 18 positive committed loss reports,
two final lethal strikes reached HP zero. 22 strike phases were not
recorded. This is upstream of native hurt acceptance, not evidence for
an invulnerability override. Version-pinned source inspection found
direct teleportTo(DDD) calls in teleportToTarget and teleportRandomly.
The new exact SELF_TELEPORT channel gates four attack-only call paths
from updateWithAttack inside the still-managed actor tick; no interception
of unrelated correction, projectile-hurt teleport, or native phase state.
Both logical sides can gate with their existing protection scopes.
Added three exact ordinary idle-entry Goal subclasses and one exact
IAttackGoal class rule (entry == 0 required, so continuation remains native),
four attack sound sites, four CameraShake sites. Ambient portal particles,
ambient sounds, death, drops, and hurt events intentionally remain native.
No attack termination, forced damage, state reset, or native defense bypass.
Teleport and late-owner suppression have explicit diagnostics; teleport
hook has optional injection semantics, so live confirmation is required.

Portable common policy suite: 110/110 passed. Offline replay of 5622
historical effect diagnostics (including both integration.15 logs) found
84 additional Cloud Golem candidates and 119 additional Endersent
candidates, zero previously matching candidates lost. The replay tests
the provenance matcher, not live owner identity or effect execution;
the 22 missing strike phases cannot be replayed as native hurt calls.
New exact rules: 22 direct sites (including four teleport paths), six
visual sites, five late-owner sites, one external helper site, four Goal
rules. Prior rule sets retained. Both loader CI and live testing remain
necessary. Verify three strike phases per nonlethal confirmed Endersent
execution and INDEPENDENT_TELEPORT_BLOCKED; verify normal movement and
attacks resume after guard break/execution. Follow with FINAL.2 audit
rather than another blanket effect expansion.

### FINAL.1i–l — limited Cataclysm/Legendary Monsters effect tuning (integration.17)

Approved after integration.16 runtime feedback: first-form Cloud Golem
improved but second-form lightning and beam remained conspicuous;
Endersent movement and damage delivery improved. No additional damage
override, movement hook, goal lifecycle control, or animation changes.

Cloud Golem LM Forge 2.2.4: inspect both forms' updateWithAttack,
attackParticle and helper paths. Add three exact raw-class SHA-256
read-only LivingEntity caster adapters (LightningBoltEntity,
ElectricityEntity, EnergyBeamEntity). Constructors set caster before
insertion; the insertion result is discarded. Six lightning call paths
include the exact nested spawnDoubleThunder caller, six Electric Burst
sites, one Energy Beam site and two additional Tornado sites. Require
the same protected actor tick, actor class fingerprint, registry ID,
exact source path, same level and actual caster identity. No cancellation
of existing independent entities. The Beam ambient particle at aiStep
283 and first-form cloud ambient particle at 218 are not attack-specific.
State 21 phase transition (Tornado 4009/4091, summonBolt 4105 and
trident thunder 4130), state 32 death and ordinary vanilla lightning
remain native. Add attack-only sounds, particles, camera shake and the
two terminal dust helper sites (same exact helper bytes).

Paladin: additional ordinary swing particles, attack sounds, visual
camera shake and dust call sites, excluding unclassified state 25 and
other phase/controller paths. Endersent: no new rule or behavior change;
direct attack sound/shake paths already covered, death/portal ambient
remain native.

Cataclysm 3.31 Forge / 3.33 NeoForge: independently audit mapped
aiStep offsets and registry IDs (not asset sound names). Additional
Scylla ordinary attack sound/particle calls, Maledictus weapon/attack
sounds and ring particles, Ignis ordinary weapon/attack sounds.
Scylla phase 21/22, Maledictus grab continuation, Ignis PHASE_2/PHASE_3
and ambiguous calls are not admitted by this expansion. Scope is the
six previously tested addon mobs, not all mobs of either mod. No new
generic suppression heuristics, namespace-wide exclusion or third-party
state mutation. Changed or absent addon classes fail open. LM byte
fingerprints only cover Forge 2.2.4; common infrastructure is shared.

133 new direct rules, nine visual rules, 19 helper rules and three
caster descriptors. Direct/visual/helper totals 446/69/20; late-owner
rules unchanged. Portable common policy tests 112/112 (including two
new exact bundled lightning/caster and phase/ambient exclusions).
Historical diagnostic replay of 6670 records (including integration.16):
312 additional matching, previously passed candidates, of which 258
are from integration.16, zero lost prior matches. Owner identity was
inferred for newly audited caster candidates only; replay is not a
runtime test or a count of actual particles emitted. Energy beam is
statically audited but not observed as an entity spawn in these logs.
Already-created attack entities, ambiguous client renderer effects,
and unverified paths remain limitations. No early attack termination.
Both loader CI and runtime checks required; on success proceed to
FINAL.2 runtime review and FINAL.3 final audit, restricting further
fixes to verified release-blocking regressions.

## FIX.FINAL — integration.20

Approved final audit fixes based on c2a6a0a25cc6aad0a259b9f4b5b67b3165de050f. PvE Resurrection arbitration now requires the strict existing control grant and a read-only epoch sample (PvP keeps its existing ownership mechanism). Debug commands distinguish guard breaks and in-progress native stuns; the native transaction has a re-entry guard. Native defense bypass requires a committed start receipt on the exact task, and the outgoing execution-tag exception requires an exact confirmed strike. A stale CE UUID can release EFPI's Posture lock after its existing grace only if the observed registry proves absence; a live or unknown task is never forcibly stopped. Diagnostics are opt-in, with shared `-Defpi.executionDiagnostics=true` and existing narrow flags; gameplay remains independent. NeoForge includes both shared golem regression suites, and CI verifies the new control classes and rule resources. FINAL-006 (same-name execution tail ownership) remains deferred. Full CI and representative live verification remain required before release.


## SOUND / release preparation

Baseline: `d8f67883bff669530a191167ba9217c77853f893` (integration.20).
CE's standard execution events play both CE-specific sounds; Dawn Day 20.15.1.22.0's light greatsword execution defines its own grab and hit sounds instead. The reported CE sound absence resolved after removing Dawn Day in the live test. No execution sound injection or third-party audio modification is introduced.

For EFPI-confirmed PvE guard breaks, enqueue one fallback sound per exact entity and drain the server-tick batch at the end of the server tick. Both conventional boss tags and the native EF BossPatch interface are positive boss evidence. Unknown mobs use the normal sound. Observe EF's native HurtableEntityPatch neutralize sound path without canceling it; when either native neutralize sound is observed for that exact mob in the same batch, drop the fallback. Unrelated sounds, mobs, PvP and native-only breaks remain unaffected. The optional observer targets the inspected EF method; other mods' independent sound paths or future asynchronous native playback are not covered by duplicate avoidance. Server stop clears the batch. The setting is server-only, defaults true and does not change packet layout.

Release label and archive filenames no longer include integration suffixes. The package verifier checks the version-derived distributable filename, new shared classes and observer registration in both editions. Final CI and representative in-world checks (normal/boss sounds, config off, no duplicate native neutralize sound, normal executions) are required before publication. Existing deferred limitations are not promoted to guarantees.
