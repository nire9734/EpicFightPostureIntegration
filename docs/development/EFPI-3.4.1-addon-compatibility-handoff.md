# EFPI 3.4.1 — COMPAT.FIX handoff (2026-12-18 JST)

## Fixed base and scope

- Main at start: `f65b88286718fb683e25f93405b7da010e277c24` (release 3.4.0, including final yaw changes). Baseline Actions run 50005162805: success.
- Research at start: `cae825fb1803f58ebf6a3bc8d8d33ed4c095e0b0`; read both compatibility research documents, including follow-up. Reporter configuration is not established. Developer reproduction described in the assignment is distinct.
- Working branch `fix/3.4.1-addon-compatibility`. No main merge, version change, release or publication.
- No root AGENTS.md found in the recursive Git tree. Existing Gradle and CI contracts retained. No parry SHORT override change. No late-admission snapshot change.

## COMPAT.FIX.0 — completed within stated evidence

Re-read the released EFPI execution placement/type checks, native golem adapter, common posture eligibility, build configurations and CI workflow. Re-read CE public source at ed79c262dd0edc8fe21f239cefe8e55fef1812f4. Acquired two actual CE JARs from Library and inspected class-file method references and invoke order:

| JAR | SHA-256 |
|---|---|
| Forge 2.3.8.1 | 2200b19f3d95a46a70106be02fe3f16931d6040b7b407fafa88a1ced0e7f3c7d |
| NeoForge 2.3.8 | 2ead4bb2ce522bc8427d58676d873b5b694601488f5fc8848b0a4d6bf0b9617c |

Both have the same two-patch getExecutionType descriptor. Invocation order at bytecode offsets 43/60/80/100/131/144: item, category, entity API, entity datapack, custom canUseCustomType, custom getExecutionType. Normal and automatic forced paths call it before placement and use its returned Type for offset/start-event/task. Explicit forced path uses supplied Type directly. The compile-min CE 2.3.6 and 2.3.3.1 and the More/Merlin/Avalon JAR observations are supported by the research documents, not independently materialized in this turn. No dependency JAR is committed. The isolated workspace has a Java runtime but no javac/javap or Gradle cache; direct repository clone is not authenticated. Use connector-backed Git and branch CI for compilations.

## COMPAT.FIX.1a/b — implementation candidate

Both loaders capture the actual category resolver output using invocation-local MixinExtras Share. The original external callback is invoked exactly once and retains its return value. The existing CE CustomExecuteEntity.canUseCustomType predicate is wrapped solely to observe its actual result, not alter it. A fallback is possible only at the ordinary resolver return when:
- the same non-null category candidate was actually declined by the custom predicate and is still the final result;
- target is exactly native IronGolemPatch with native golem and available dedicated animations; executor is a player with humanoid armature;
- selected Type is not a CE canonical Type, and its valid victim uses a humanoid armature (not a compatible golem clip or an unknown rig);
- deterministic standard category pair and both valid standard attacker/golem victim clips are available.

This is an invocation-local provenance gate: item selection bypasses category; entity/API/datapack override bypasses the custom predicate; a successful custom conversion is not a decline; an absent injected observation fails closed. No registry callbacks are rerun and no new state persists. Category equality uses built-in Epic Fight category identities, not item IDs or addon IDs. Verified canonical table: TACHI/UCHIGATANA -> TACHI, SWORD/LONGSWORD -> SWORD, DAGGER -> DAGGER, SPEAR -> SPEAR, AXE -> COLOSSALSWORD, TRIDENT -> GREATSWORD. The nondeterministic GREATSWORD category, FIST, unknown/custom categories, non-player executors and unknown/non-humanoid victim rigs are deliberately excluded. Compatible third-party golem Types remain untouched. Existing native conversion of the complete canonical pair supplies the dedicated victim and offset. Placement, event, task, timing, damage and yaw code is unchanged. No fallback on terrain/placement failure. No change to the assassination resolver or explicit forced Type.

Both loaders share the same policy and tests. New unit tests cover identity and observed-decline requirement, all deterministic pair tokens, exact-once canonical lookup, unavailable/unknown preservation. They do not simulate actual Mixin application or animation/task state. CI and real-game validation must certify that boundary. The optional call sites should not fail startup merely because a future CE build lacks them; verify actual injection counts and runtime behavior on supported versions.

## COMPAT.FIX.2a — safe negative design result, no eligibility bypass

Merlin 1.0.1's native patch must remain the owner. Research shows IgnisPatch extends MobPatch implements IAvalonPatch, with custom IgnisArmature not HumanoidArmature, all stun clips null, applyStun false, no CE CustomExecuteEntity, and Avalon AI goals not covered by CE's stopCurrentBehavior. EFPI's inspect rejects missing NEUTRALIZE before exposing posture, and CE also independently rejects target support. Merely replacing a hit animation, registering a Type, or showing the HUD cannot solve both contracts. Phase transitions at HP 70%/40%, attack combos, shield/phase events, rig-dependent renderer, death and recovery would require a provider-coordinated contract. Do not replace the patch, fake stun success, relax eligibility or show an unusable bar.

Full implementation is deferred for safety under the user's explicit fallback clause. Recommended path is a Merlin-side or agreed optional adapter providing dedicated rig clips and successful interrupt/recovery, CE CustomExecuteEntity and matched execution pair, phase/special/immune guards, Avalon goal cancellation and restart, death semantics, renderer and client sync. Exact Merlin/Avalon/Cataclysm/Lionfish JARs and runtime instrumentation must be available before approving such an adapter. Merlin-absent flow unchanged. Distinguish I2 late-admission pristine snapshot from a permanently rejected Merlin patch; the former cannot fix the latter and remains separate.

## COMPAT.FIX.3/4 — pending validation

CI: `Build (Forge + NeoForge)` on pull_request or workflow_dispatch; fix branch pushes are not included in the existing workflow trigger. Use a draft PR solely for build/test, or manually dispatch workflow against the branch; no merge. Record commit-specific status, then audit changes and package contents. A passing build is not proof of the optional Mixin call sites at runtime.

### Consolidated practical game matrix

Use disposable Forge profile: Minecraft 1.20.1, Forge 47.4.28, EF 20.15.2 ([Modrinth Epic Fight](https://modrinth.com/mod/epic-fight)), [CE 2.3.8.1](https://www.curseforge.com/minecraft/mc-mods/combat-evolution/files/10130990), [WoM 2.0.171](https://www.curseforge.com/minecraft/mc-mods/weapons-of-miracles-epicfight/files/8632596), [Nightfall 3.4.2](https://www.curseforge.com/minecraft/mc-mods/epicfight-nightfall/files/9015395) and its existing dependencies. [More Execution Animations 1.5](https://www.curseforge.com/minecraft/mc-mods/combat-evolution-x-more-execution-animations/files/9349877) directly depends on EF and CE. Keep HUD ALWAYS, battle mode and flat unobstructed ground. Test control without More, then same profile + More, one restart. Use fresh golems per case; distinguish direct attack and parry; use 20.15.2 to exclude unrelated SHORT override.

| Case | Expected candidate behavior |
|---|---|
| Both profiles, evil_tachi and kusabimaru, direct attack then normal key | CE canonical TACHI + golem full2, (1.75,0,0.2), rotation 0, 100 ticks; normal event/task and paired playback |
| Both profiles, same weapons, parry then normal key | Same pair if guard break present |
| More profile, sword, dagger, spear, longsword, trident and axe (control) | Known deterministic canonical pair on incompatible category; axe standard unaffected; actual dependent weapon capability determines category |
| More profile, ordinary humanoid, both target weapons | Original More TACHI/KATANA retained |
| Both profiles, assassination on idle golem from behind | Existing native assassination behavior; no ordinary fallback |
| Both profiles, forced automatic, player executor | Same resolver behavior; force explicit type remains unchanged, incompatible victim rejected |
| More profile, compatible entity-specific type and incompatible explicit item/entity types | Compatible untouched; explicit incompatible remains rejected; no fallback or second callback |
| Both, obstructed geometry/no valid candidate | Native placement failure, no task/damage; no fallback retry |
| Every successful execution | Initial/final position/yaw, paired clip phase, damage exactly once, recovery/death and no leaked execution lock |

Explicit CE force command in 2.3.8.1: `/combat_evolution execution <executor> <target> false` and same command with `type "combat_evolution:tachi"`. Confirm exact arguments using tab completion. Also run with guard-break-required true where applicable. Record video, latest.log, diagnostics TSV #mods and relevant entity rows, and actual Mixin application if possible. NeoForge: 1.21.1, NeoForge 21.1.268, EF 21.17.3.1, CE 2.3.8 and compile-min 2.3.3.1; normal golem, assassination, auto/explicit force and yaw regression; More is Forge-specific in researched inputs.

Ignis negative and control: [Cataclysm 3.31](https://www.curseforge.com/minecraft/mc-mods/lendercataclysm/files/8246047), [Lionfish 3.0](https://www.curseforge.com/minecraft/mc-mods/lionfish-api/files/8095554), [Avalon 20.12.6.5](https://www.curseforge.com/minecraft/mc-mods/epic-fight-avalon/files/8849430), optional [Merlin 1.0.1](https://www.curseforge.com/minecraft/mc-mods/merlins-epic-boss-cataclysm/files/7412082). Merlin absent: existing eligibility, initial display, direct/parry, break, execution, recovery, AI, phase, attacks, death, reload/retracking. Merlin present: confirm effective patch and MISSING_NEUTRALIZE, no EFPI bar/invalid execution; boss AI/phase/death intact. This is a negative safety test, not full compatibility. Record server/client diagnostic rows separately. I2 separate test: without Merlin, existing tracking before refresh/OP approval and compare initial pristine/snapshot after retracking or valid Posture damage; report independently, no change here.

### Resume

Check latest main and this work branch, commit-specific CI, then retrieve exact external addon JARs (if not accessible, ask user to supply) and evaluate runtime Mixin application/reproduction matrix. Do not claim the reporter uses either addon without evidence. Do not merge, bump or publish until separately authorized.

## Follow-up — reported persistence (2026-12-18 JST)

Developer reports Kusabimaru parry -> guard break -> normal execution, CE red position message persists. Exact running EFPI artifact and EF version not yet confirmed; do not infer new failure mechanism from message alone. Candidate baseline Actions 50264587822 all three jobs passed. Attached More 1.5, Merlin 1.0.1, Avalon 20.12.6.5 SHA-256 match the research records. Direct javap confirms More's TACHI/KATANA category registrations, canonical BIPED references, offset ~1.2/rotation -10/100 ticks, empty mixin list. Merlin's getHitAnimation returns null and applyStun returns false unconditionally, IgnisPatch extends MobPatch and implements IAvalonPatch, IgnisArmature extends Armature.

Added diagnostic instrumentation only; no new fallback change, no placement search rerun, no eligibility relaxation. Default-on for the temporary diagnostic candidate only (disable with -Defpi.golemExecutionDiagnostics=false; must remove or default off before release). Bounded stage/reason rate limit, player/native iron golem type/server only. Search latest.log for [EFPI GOLEM_DIAG]. CATEGORY_CAPTURED -> CUSTOM_ACCEPTED_false -> RESOLVER_RETURN (same=true declined=true) -> FALLBACK_APPLIED -> POSITION_OK expected. VICTIM_REJECTED vs CE_POSITION_NULL vs TRAVEL_REJECTED distinguishes failure. If no diagnostic line, confirm exact installed artifact, loader, version and active hooks. Compare normal direct-attack break with parry break at EF 20.15.2 before changing combat logic. No main merge.


## Follow-up 2 — diagnostic evidence and attacker rig contract (2026-12-18 JST)

Developer confirms prior candidate CI 50264587822 and EF 20.15.2. Subsequent diagnostic latest.log (20261218-093326; raw log not committed), lines 579–590, two attempts at ticks 88 and 201:
CATEGORY_CAPTURED UCHIGATANA (More katana_execute / katana_execute_hit) -> CUSTOM_ACCEPTED_false -> RESOLVER_RETURN same=true declined=true -> EXECUTOR_RIG -> VICTIM_REJECTED. This is a rejection before CE's geometric position search, not evidence of insufficient space or the separate EF 20.15.3 SHORT override. Normal-attack control not yet performed. Installed More 1.5, CE 2.3.8.1, EF 20.15.2, Avalon 20.12.6.5, Nightfall 3.4.2, WoM 2.0.171, Merlin 1.0.1.

Verified Forge EF 20.15.2 (SHA-256 e8029554e4056da805edd4a86b99fc872c9ec4e6b4d2e7658a4184a6f8754e43) and NeoForge EF 21.17.3.1 (8b882554cf10086398340fbdc741819ee72a801a3adce516c7f4768326a39526) Armature/Joint APIs; canonical BIPED has 20 joints, named paths used by bound-transform lookup; EF root collider shortcut compares root name and id. Avalon 20.12.6.5 LivingEntityPatchMixin can return alternative armatures on equipped IChangeArmatureItem / IAvalonAnimationItem; old log cannot establish the concrete returned rig or its owner.

Replace nominal player HumanoidArmature class gate in fallback only with required canonical attacker rig structural validation (same named parent paths, valid per-rig registration, root identity; extra sibling bones allowed). Capture actual executor armature once; do not replace patch/rig, change victim-only clips, relax victim check or touch placement/yaw/assassination/explicit selections. New diagnostic EXECUTOR_LAYOUT_OK_<class> or EXECUTOR_LAYOUT_MISMATCH_<class>_<reason>. Four unit tests use real Armature/Joint API with synthetic skeletons. Static structural compatibility is not proof of actual playback or matching bind poses.

Next: verify commit-specific Forge/NeoForge CI; install new Forge artifact only after success, retest Kusabimaru parry break -> execution, direct attack break -> execution, then evil_tachi and controls. Return latest.log regardless of success. If mismatch appears inspect the reported rig and actual assets/API; do not bypass safety. If fallback applied but CE_POSITION_NULL or TRAVEL_REJECTED appears, investigate actual native placement phase. Merlin safety limitation unchanged. Diagnostic default-on remains temporary; remove/default-off before release. No main merge/version change/release.


## Follow-up 3 — positive live evidence (2026-12-18 JST)

Developer reports both Evil Odachi and Kusabimaru executions succeeded on the new candidate (6c811c80dfc337b87d31ee4bb4c6370b5ebbeca7, CI 50268260072). Latest.log 20261218-094533, SHA-256 9a5c38d9e802965386cda9211d5fba5bf5f35611143d5446c0decb2398a58d00, lines 581–604 (raw log not committed):
- TACHI ticks 147/330: More tachi_execute/tachi_execute_hit -> category capture + custom decline + same resolver result -> EXECUTOR_LAYOUT_OK_HumanoidArmature -> FALLBACK_APPLIED -> POSITION_OK (2/2).
- UCHIGATANA ticks 553/743: More katana_execute/katana_execute_hit -> category capture + custom decline + same resolver result -> EXECUTOR_LAYOUT_OK_Armature -> FALLBACK_APPLIED -> POSITION_OK (2/2).
- Each canonical pair: combat_evolution:biped/skill/execution/execution_tachi + epicfight_posture_integration:iron_golem/executed_full2, offset (1.75,0,0.2), rotation 0, duration 100 ticks. No rejection in these four attempts. The plain Armature for UCHIGATANA confirms why the previous nominal gate failed; actual owner of the substituted rig is not established solely by these logs. Developer success report establishes ordinary execution; log establishes resolver/placement, not the exact damage/rotation/frame sequence or break source. Do not infer distinct direct/parry trials from the count alone.

CI for tested code: NeoForge 1.21.1 (Java 21) (job 155043731189): success; Forge 1.20.1 (Java 17) (job 155043731507): success; Windows Gradle bootstrap (job 155043731592): success. Forge and NeoForge build/tests/JAR verification succeeded; Forge artifact 17214325910, NeoForge 17213087961.

Next: confirm whether each of the four trials was direct attack or parry, check visually aligned playback/rotation, damage and recovery. Prioritize controls on ordinary humanoids with More, golem assassination and auto/explicit force, no-More and standard weapons, actual blocked placement; NeoForge live regression remains open. Keep diagnostic on in this tested candidate during remaining tests, then remove/default-off and rebuild before release. Ignis Merlin safety limitation and independent delayed-sync concern unchanged. No main merge, version bump or release.


### Developer confirmation of four normal-execution trials

Developer explicitly confirms both weapons were tested with both direct-attack and parry Posture breaks, all successful. Position, rotation, animation and damage had no perceptible problems in manual observation. Combined with the preceding log, this closes the four reproduction cells in the tested Forge profile; the individual tick-to-break-source mapping and exact frame/damage accounting are not independently logged. Other mob, no-More, assassination, force and blocked-terrain controls remain open. Continue using the same tested diagnostic candidate for those controls.


### Live regression controls — developer report

Same diagnostic candidate and More-installed Forge profile requested; developer reports five of five controls passed: Evil Odachi and Kusabimaru assassination on Iron Golem, Evil Odachi and Kusabimaru ordinary execution on zombie, standard Epic Fight sword ordinary execution on Iron Golem. This is manual pass evidence; exact original external animation IDs for zombie were not independently logged and the specific sword item ID was not reported. Combined with four reproduction cells, nine manual pass cells. Remaining: confirm native More animation on zombie, automatic/explicit forced execution, genuinely obstructed placement, no-More profile and NeoForge live controls. Do not claim the full matrix or Ignis support complete. Continue same candidate; no code modification.

## COMPAT.FIX.2a — deeper Ignis contract investigation

See [EFPI-3.4.1-ignis-merlin-design.md](EFPI-3.4.1-ignis-merlin-design.md). Exact Cataclysm 3.31 and weapon data addon 1.0 supplied and inspected. Three blockers independently verified: permanent null/false stun, non-Biped rig with no safe dedicated pair, no CE custom contract. Merlin suppresses Cataclysm's native animation getter/setter and replaces goals, so wholesale replacement is unsafe. Cataclysm damage and death contracts additionally constrain any future adapter. No production changes; existing negative host test expanded. Next validate runtime baseline with/without Merlin, then design verified optional adapter only if all A–D requirements can be met. Late initial sync remains separate. Golem artifact remains unchanged.


### Additional live controls and command correction

Developer confirms all four previously requested no-More Forge controls passed (Evil Odachi, Kusabimaru, standard sword ordinary golem execution, golem assassination). Automatic-type force execution succeeded (exact More profile not separately specified in report). Explicit-type command was rejected at command entry; not a proven execution failure. Direct CE 2.3.8.1 CEExecutionCommand.register bytecode uses Brigadier StringArgumentType.string(), not a ResourceLocation argument, for execution_type; namespaces contain a colon and must be quoted. ExecutionTypeManager registers combat_evolution:tachi, and the registered suggestions wrap type names in quotes. Correct command: /combat_evolution execution @s @e[type=minecraft:iron_golem,sort=nearest,limit=1] false type "combat_evolution:tachi". Retest explicit with this syntax (fresh golem, flat ground, held weapon, operator permission). Blocked geometry test still unreported. Same candidate JAR, no production change.


### Explicit force negative control (clarified)

Developer reports corrected quoted canonical TACHI command returns "execution failed" with every held weapon. CE 2.3.8.1 explicit overload directly consumes the selected registry Type (combat_evolution:tachi uses Biped EXECUTED_FULL2), does not run ordinary resolver or CustomExecuteEntity.getExecutionType; the held weapon does not reselect the explicit type. EFPI's forcedGolemPlacement wrapper rejects final non-IronGolemArmature victim before CE placement/movement via allowsPlacement, reason FORCE_VICTIM_REJECTED. This is the intended explicit-incompatible negative control, not a requirement to relax validation or silently substitute. Runtime exact rejection reason not independently logged in this trial; ask latest.log to corroborate. No separately registered golem-specific type was added for explicit selection; automatic force uses compatible resolver and passed. Prior instruction to expect explicit canonical TACHI success was misleading. A positive explicit golem-specific type trial would require a genuinely registered compatible type; no new registry entries requested. Still verify blocked geometry on automatic/normal execution.


### Explicit force negative control — confirmed

Developer supplied latest.log excerpt at 19:04:35 JST, tick 137, stage=PLACEMENT reason=FORCE_VICTIM_REJECTED, attack=combat_evolution:biped/skill/execution/execution_tachi, victim=combat_evolution:biped/skill/execution/executed_full2, offset=(1.35,0,0.2), rotation=0, ticks=100. Confirms the explicit incompatible canonical type was rejected before CE position search, task registration and movement, rather than a generic command/terrain failure. Count as passing intended negative control (not positive explicit compatible type support). Cumulative 14 positive manual test cells + 1 negative control. Actual blocked geometry, explicitly registered compatible custom type, and NeoForge live controls still unverified. No production changes.


### Golem representative Forge validation complete

Developer reports obstructed geometry correctly refuses ordinary/automatic execution. Combined 14 positive cells and 2 negative controls incl explicit incompatible type and observed obstructed terrain; no log supplied for latter in this turn. Representative Forge matrix closes; registered compatible explicit custom type, additional categories, NeoForge runtime, and full matrix remain limited/unverified. Existing candidate diagnostic remains on until final cleanup. Do not merge or release.

### COMPAT.FIX.2b.1 — isolated animation prototype

Initial Forge-only asset stage implements original procedural neutralize and victim previews plus strict 14-joint tree verification and tests. Opt-in JVM property efpi.experimentalMerlinIgnisAssets=true restricts registration to exact versions and known rig; no new EntityPatch/Mixin, no eligibility change, no automatic playback. Do not treat this as functioning Ignis gameplay support. See design doc for next steps. Continue with visual calibration in isolated world, then explicit stable-state and paired CE bridge only after evidence. No need for normal test players to enable preview flags.


### COMPAT.FIX.2b.2 — safe-point and manual preview candidate

Previous asset stage CI 50274123918 all three jobs succeeded. Added pure phase/idle/known-inactive-combo policy + tests, and guarded operator preview/status command (see design doc). Preview is default off and exact-version gated. No automatic stun, guard break, CE pairing or posture eligibility effect yet. Next: candidate CI, disposable-world command visual validation, exact active state/phase/AI observations; then evaluate true NEUTRALIZE adapter and CE custom paired type. No main merge/version bump/release. No additional external JAR needed for this stage.


### COMPAT.FIX.2b.2r — actual server idle contract

Developer's runtime status from a534da69 / CI 50275499263 (all jobs passed) repeatedly reports NOT_IDLE, phase=0 HP=450/450, epicfight:empty, combo=false, inaction=false, canBasicAttack=true, both assets=true. The command itself works; previous gate incorrectly required client locomotion animation on the server. Direct EF 20.15.2 ServerAnimator and AnimationPlayer bytecode: player initializes with Animations.EMPTY_ANIMATION; after action completion and no nextAnimation, animator installs exactly EMPTY_ANIMATION and soft-pauses. Its empty clip may already be ended. Fix only this opt-in manual preview: require exact native ServerAnimator class, actual and real animation identity with canonical EMPTY_ANIMATION, known absent nextAnimation, no hard pause, passive native state incl no knockdown. No registry-name matching, no admission for links, queued or unknown actions. Prior independent HP/phase, combo, living, asset and rig gates remain. New 96-case Boolean/unknown queue test accepts exactly one combination. No gameplay, eligibility, sync, CE task or AI change. Retest status then neutralize/victim on the same isolated profile once new CI passes; verify playback/recovery rather than assume success from request. No new external JAR needed.
