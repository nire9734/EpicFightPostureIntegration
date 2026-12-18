# COMPAT.FIX.2a — Merlin Ignis compatibility contract and candidate design

## Scope and evidence

Baseline main f65b88286718fb683e25f93405b7da010e277c24, work parent 878ab5f7a20b78b728ad1ea585f040269d131071. Developer's Forge environment from latest(20261218-094533).log includes the following exact artifacts; original logs and JARs are not committed. Direct local bytecode and archive metadata inspection, not runtime Ignis observation.

| Artifact | SHA-256 |
|---|---|
| meb_cataclysm-1.0.1.jar | 4f2d414712f9ac58c9b475bae1e05c701f6529726483b95cab309358a4cee323 |
| epic_fight_avalon-20.12.6.5.jar | 2520f6e9693ba81faf8ab6083f1bd98bef9658886578482a6896ec7e4029939e |
| L_Enders_Cataclysm-3.31.jar | c29dcf940168208517b72f2d9965828b106a6b94cbea55d5001558c69a27b362 |
| EpicFight_X_L_Enders_Cataclysm-1.0.jar | 4c9d2b2f21f9ca2263d30fe160e9841b3a15fcac2ccbc219a05e626d91568925 |
| CombatEvolution-2.3.8.1-Forge-1.20.1.jar | 2200b19f3d95a46a70106be02fe3f16931d6040b7b407fafa88a1ced0e7f3c7d |
| epic-fight-20.15.2-mc1.20.1-forge | e8029554e4056da805edd4a86b99fc872c9ec4e6b4d2e7658a4184a6f8754e43 |

Lionfish API 3.0 installed per log; exact JAR later supplied and inspected (SHA-256 d2fdaf7e9bc53fde7da4a86ab17018a3ed6c16fc2d46de5054e5a83e2bef7871). The CurseForge reporter's actual environment is unknown.

## Three independent blocking contracts

1. Forge PostureManager and shared PostureExecutionEligibility.inspect require a nonempty, distinct, valid NEUTRALIZE animation. Merlin IgnisPatch.getHitAnimation returns null for all types (including bridge method), and applyStun unconditionally returns false. MissingHumanoidNeutralize intentionally only fills a CustomHumanoidMobPatch provider map; Merlin IgnisPatch extends MobPatch and implements IAvalonPatch, not that provider. Coverage therefore should show UNSUPPORTED/MISSING_NEUTRALIZE once initialized if this patch is effective.
2. IgnisArmature extends plain Armature. Archive rig metadata contains 14 joints, with distinct hierarchy/naming from the canonical EF Biped (20 joints). Its renderer uses this rig and separate shield mesh, phase-dependent textures. It cannot be treated as biped merely because its shape looks humanoid. Merlin's SuperIgnisAnimation exposes locomotion, death, two phase transitions, attacks and skills, no dedicated neutralize or execution victim clips. Do not copy Merlin's art/animations into EFPI.
3. CE ExecutionHandler.isTargetGuardBreak requires identity with getHitAnimation(NEUTRALIZE) for nonplayers. isTargetSupported requires target CustomExecuteEntity.canBeExecuted(executor) or HumanoidArmature. Merlin implements neither CE custom contract nor HumanoidArmature. Normal, assassination and forced routes require examination as distinct callers; returning true without paired assets or using conventional biped executed clips is unsafe.

EFPI engine only confirms guard break after successful applyNeutralize plus observed active native animation; failure recovers without incrementing completedBreaks. This must remain unchanged. The existing report already identifies the primary reason, so no mod-name heuristic or broad eligibility exception is needed.

## Ownership, AI and Cataclysm state

- Merlin EntityEventHandler registers Ignis patch, a separate vanilla renderer and IgnisRendererPatch through EF events; IgnisPatch.initAI calls base and installs AvalonAnimatedAttackGoal at priority zero. selectGoalToRemove collects all original goals. LLibrary_MonsterMixin recognizes Ignis by class name and returns NO_ANIMATION from native getter / cancels native setter; IgnisEntityMixin also disables canBlockDamageSource. Replacing only the Epic Fight patch would therefore leave original Cataclysm AI/animation hooks suppressed, not restore original combat. Never do this.
- IgnisPatch.tick calls base then, on server outside EF inaction, triggers PHASE_1 below 70% and PHASE_2 below 40% subject to current phase. Those clips run callbacks that mutate boss phase, music, and attack-related state. Its movement/look/rotation logic also runs outside inaction. AvalonAnimatedAttackGoal.tick advances behavior timers and checks canBasicAttack for an active series, inaction before selecting a new series. Both inaction and attack-forbidden flags are required for any new break/victim clip; never simply freeze the entity or clear all goals. Before implementing, inspect exact state transitions at end of an attack/combo, and avoid interrupting phase events or special actions with outstanding obligations.
- IgnisPatch.getArmature modifies entity AABB based on inaction, so avoid polling it or assuming constant geometry. New neutralize requires placement compatible with the inaction-sized hitbox; CE must retain real obstacle checks and paired offsets.
- Cataclysm 3.31 Ignis_Entity.hurt (m_6469_) contains phase-specific damage reduction (phase zero <= 2/3 HP, phase one <= 1/3 HP) and native animation-dependent rejection, shield durability and counter paths. The parent LLibrary_Boss_Monster.hurt checks invulnerability, clamps damage, applies range rules and damage bucket. Merlin disables some native animation checks, but does not erase HP threshold/cap/range rules. Do not override these, change shield state, set HP directly or force phase numbers. Phase thresholds differ between Merlin and native damage handling; execution crossing thresholds, especially a lethal finishing hit, must be observed, not presumed safe.
- LLibrary_Monster death tick uses native death animation duration to drive death update, independent of EF death clip. Merlin supplies its own EF DEATH living animation. CE EFEntityEventMixin can play a custom execution death animation or derive one from execution type and actual armature; a normal paired type must not cause a biped death clip. Verify death duration/loot/boss-bar cleanup against the Merlin-present control.
- EpicFight_X_L_Enders_Cataclysm-1.0.jar has only one mod class (constructor prints startup text), weapon capability JSON and metadata; no Ignis entity, Mixin, renderer or patch registration in archive.

## Candidate solution (design only; not admitted yet)

Recommend a narrowly scoped optional adapter on the effective Merlin IgnisPatch, preserving its instance, rig and all renderers, not an EFPI replacement. Only Forge, verified version and class/layout; optional target linkage must be gated at startup, no repeated reflection, no external JAR distributed. A future implementation must have all of:

A. Register original EFPI-created guard-break and paired victim animation(s) for the actual runtime Merlin rig; prove rig/asset validity on both client and server on reload. Use no Merlin motion data in repository. No reuse of Biped or Iron Golem victim clips. For candidate first pair, a single canonical CE player attack with synchronized original victim animation and boss-specific offset/timing; no blanket category fallback. Need inspect CE explicit resolution, force and custom type validation before choosing when to accept; no assassination of a boss by default.

B. Make real NEUTRALIZE accessor visible (stable identity) to the same patch and both EF and CE. Implement a success-reporting NEUTRALIZE path that only starts in explicitly safe state, validates actual playback and length; preserve all other stun types as Merlin implemented. Safe-state proposal: server, living, not in phase transition/pending phase boundary, not acting/mounting or continuing a hazardous special action, ready animator; avoid assuming native NO_ANIMATION signifies idle due to Merlin Mixin. If state is ambiguous, reject and let EFPI recover normally; no fictitious successful stun. If idle-only means parry/direct breaks frequently fail, design an explicit bounded safe-point deferral with real ownership rather than claiming full support; not in this change.

C. Bridge CE's CustomExecuteEntity contract narrowly, only when adapter and paired assets are valid, with per-type and per-state gates distinct from general target support, no bypass of explicit requested incompatible types, no changes to native geometry. Actual custom victim/death clips, paired attack, hit detection and damage timing must be proven. Never allow unguarded force/assassination to replace an active phase clip. Respect CE's event and task registration/ownership and EFPI guard-break watchdog. No new per-tick scan.

D. On exit, original AI, renderer, phase callbacks and boss state resume. Do not save a bespoke stun flag as permanent state. Validate unloaded/retracked state, failed task or asset reload, player death/disconnect, target death, normal recovery; no unsupported HUD state left in client.

This is substantially more invasive than the golem category fix; do not ship A-only or B-only, or a bar-only workaround. Current safe choice is unchanged exclusion until A–D can be implemented and verified with actual client/server. A full original animation and combat-state adapter plus integration tests are required. The existing negative path is strengthened in shared PostureEngineTest to assert no initial HUD, state, break, item interruption or execution effect for permanently ineligible synthetic mob; this is not a Merlin integration test.

## Initial synchronization (separate issue)

Forge PostureSyncEvents.onStartTracking calls snapshot(includePristine=true), whereas periodic and syncNow use false. PostureEngine.snapshot with no state admits pristine only if includePristine and eligible. Merlin returns missing neutralize before armature/animator checks; it is a permanent contract failure, not an explanation of delayed initial sync. This fix does not require changing synchronization yet. If future adapter is ready only after an already-tracking client joins, retest initial pristine delivery and address late eligibility separately unless indispensable.

## Next validation

- With same Forge 1.20.1, EF 20.15.2, CE 2.3.8.1, Cataclysm 3.31, Lionfish 3.0 and Avalon 20.12.6.5: spawn Ignis with Merlin, capture diagnostic TSV (entity cataclysm:ignis, mods, patch and server outcome), observe fight/phase/skills/death and absence of EFPI HUD; this is negative control, not a functional pass. Repeat with Merlin removed (other mods unchanged) for existing EFPI Ignis support. Compare normal direct and parry, break/recovery/execution, lifecycle/retrack.
- Before committing adapter production code, finalize native animation binding and actual safe-state conditions, inspect CE resolver/phase APIs and optional Mixin plugin support. Prototyping original animations without copying any external assets; gated independently, no integration until A–D and live phase/death tests pass. Full test matrix remains open.


## Lionfish API 3.0 follow-up

AnimationHandler.sendAnimationMessage on server calls IAnimatedEntity.setAnimation then sends the registered animation index to tracking clients; updateAnimations reads getAnimation, handles NO_ANIMATION and tick/end events. Merlin's Ignis-only native getter/setter Mixin means the Lionfish mechanism cannot be used as reliable active-combat evidence or a way to enter stun; even a sent native animation packet is not proof the animation was accepted. Retain the EF animator as the authoritative active clip and verify death tick/packet cleanup in the actual combined profile. All requested JARs are now available. No production change.


## COMPAT.FIX.2b.1 — isolated original asset implementation

Forge-only preview classes under animation package: MerlinIgnisRig validates the exact 14 joint named parent paths and registered identities, MerlinIgnisPreviewMotion creates original joint-local brace/recoils with fixed root, MerlinIgnisPreviewAnimations opt-in registers two clips only for exact known dependency profile, using EF Armatures.get for the existing addon accessor (no external class linkage); PostureAnimations calls preview builder. No addon assets are reproduced or packaged. LongHitAnimation and ExecutionHitAnimation provide distinct standard EF/CE playback states, no damage/phase events are authored. Direct CE getExecutionAttackAnimation builds two hit windows (0.76–0.93, 3.16–3.36 seconds), 5 seconds nominal; preview victim reacts at window ends, neutralize preview 3 seconds. Exact visual direction, player contact, hitbox, offset, playback speed, phase and death behavior remain unverified; no pair selection yet. Preview default off, no EFPI path can automatically start it. Tests exercise expected vs reparented synthetic rig and generated tracks/timing, not actual Merlin animation execution. Preview registration errors fail closed; asset loading on a changed rig rejects the clip. Next verify build then registry/load in isolated exact-version client and visual motion; design stable-state proof for an idle-only initial adapter and actual CE paired placement before any gameplay admission. No production support declaration or HUD change.
