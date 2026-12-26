# Epic Fight Posture Integration

Adds a server-authoritative Posture system to Epic Fight mobs: attacks and parries reduce Posture, an empty bar causes a guard break, and Combat Evolution (CE) can then execute the mob. Optional PvP Posture uses Epic Fight's player stamina; PvE execution and assassination also have shared targeting and positioning rules.

This README is for developers. Player documentation lives on the distribution page; release notes are in [CHANGELOG.md](CHANGELOG.md).

## Editions

| | Forge | NeoForge |
| --- | --- | --- |
| Minecraft | 1.20.1 | 1.21.1 |
| Loader | Forge 47.4.10+ (47.x) | NeoForge 21.1.219+ (21.1.x) |
| Epic Fight | 20.14.17–20.14.x, 20.15.1–20.15.x | 21.17.3.1–21.18.0 |
| Combat Evolution | 2.3.6–2.3.x | 2.3.2–2.3.x |
| Optional | GeckoLib 4.8.4, Lionfish API 3.0 | GeckoLib 4.9.3, Lionfish API 3.1 |
| JDK | 17 | 21 |
| Project | `forge-1.20.1/` | `neoforge-1.21.1/` |

Epic Fight 20.15.0 is excluded on Forge because it lacks a required API. The compile-time Epic Fight pins are 20.15.5 (Forge) and 21.18.0 (NeoForge). Dependency pins are in each project's `gradle.properties` and `build.gradle`.

## Repository layout

| Path | Contents |
| --- | --- |
| `common/src/main/java` | Loader-independent code: Posture math and state, config policy, renderer discovery, rig analysis and skinning |
| `common/src/main/resources` | Shared animation assets, including the four native iron golem clips |
| `common/src/test` | Tests for the shared code, plus rig fixtures in `resources/rig-fixtures/` |
| `forge-1.20.1/` | Forge adapter: events, networking, mixins, renderers, config |
| `neoforge-1.21.1/` | NeoForge adapter, same responsibilities |
| `tools/` | Python script that compares Forge and NeoForge renderer reports (tested in CI) |
| `.github/workflows/` | CI: both builds with tests, plus a Windows Gradle bootstrap check |

**Shared sources.** Both projects compile `common/` directly; there is no separate common artifact.

- Both loaders package `common/src/main/resources` directly.
- Forge adds all of `common/src/main/java` and `common/src/test/java`.
- NeoForge lists each shared file with `include` in `neoforge-1.21.1/build.gradle`. **When you add a common file or test, add it there too**, or NeoForge will not compile or run it.

Keep game-independent logic in `common/` so both loaders behave the same and it can be unit-tested. Loader-specific API calls stay in the adapters.

## 3.5.0 development status (unreleased)

See [the cumulative audit and remaining gates](docs/3.5.0/FINAL.CLEANUP.md) and [the in-game test plan](docs/3.5.0/FINAL.1-TEST-PLAN.md). Actual native execution input, heading, golem pair fallback and parry compatibility improvements are distinct from experimental registry/matching, render-only retargeting, contact, pair motion and terrain/session planning. The latter do not automatically authorize new Posture targets, install converted gameplay clips or reroute native tasks. [RUNTIME.1A](docs/3.5.0/RUNTIME.1A.md) starts automatic limited guard-break visual correction on EFPI-owned humanoids; the full managed gameplay integration remains in progress. EF and CE remain the core combat dependencies; MEA and weapon addons are optional.

## Building and testing

```sh
cd forge-1.20.1 && ./gradlew clean build      # Java 17, Gradle 8.8 wrapper
cd neoforge-1.21.1 && ./gradlew clean build   # Java 21, Gradle 9.2.1 bootstrap
```

The wrappers download and verify their pinned Gradle versions; on Windows use `gradlew.bat`. `build` runs the tests, and JARs are written to each project's `build/libs/`.

For the unreleased 3.5.0 branch, the candidate JARs are `epicfight-posture-integration-forge-1.20.1-3.5.0.jar` and `epicfight-posture-integration-neoforge-1.21.1-3.5.0.jar`. Do not distribute the Forge slim intermediate or source/Javadoc jars. Both release builds are checked by CI before publication.

CI (`.github/workflows/build-neoforge-port.yml`) runs on pull requests, pushes to `main`, version-named release branches (for example `3.4.0`), and `diagnostics/assassination`; it also supports manual dispatch. Shared tests cover range and placement math, rear-angle grace, target retention, automatic patch preparation and PvP recovery. Build success and pure math tests do not establish in-world collision, animation, or third-party compatibility.

## Architecture

### Posture (server)

| Piece | Location |
| --- | --- |
| Flow: damage, guard breaks, executions, recovery, tick and sync rules | `PostureEngine` |
| Per-entity state `NORMAL → BROKEN → EXECUTING → RECOVERING` | `PostureRuntimeState` |
| Loader operations the engine needs (Epic Fight, Combat Evolution, config, sync) | `PostureHost` (+ `PostureSettings`) |
| Balance math | `PostureBalance` |
| Attribute inputs and maximum Posture | `PostureInputs` |
| Fixed constants | `PostureTuning` |
| Defense policy (normal guard, projectile multiplier) | `GuardPosturePolicy` |
| PvP Posture on Epic Fight stamina | `PvpPostureEngine`, `EpicFightPvpHost`, `EpicFightDefenseHooks` |
| Loader adapters: event wiring, damage detection, `PostureHost` implementation | `PostureManager` (Forge), `NeoForgePostureServerEvents` (NeoForge) |

- **One engine:** both loaders run the same `PostureEngine`; only damage detection differs (see below). Change Posture behaviour there, and cover it with `PostureEngineTest`, which drives the flow through a fake host.
- **Attacks** add Posture damage from the HP actually lost, scaled by Epic Fight Impact. On Forge the HP loss is measured at the next entity tick; on NeoForge from `LivingDamageEvent.Post`.
- **Parries** and paid **normal guards** are detected by mixins on Epic Fight's `TakeDamageEvent` and `GuardSkill`/`ParryingSkill`. Their damage is a percentage of max Posture, based on the mob type's base EHP.
- **Guard breaks** apply Epic Fight's `NEUTRALIZE` stun; only a confirmed break counts toward guard break resistance.
- **Mob recovery:** Posture stays at zero during a confirmed guard break or CE execution. After a guard break ends, or after both the confirmed CE execution task and any still-playing `ExecutionHitAnimation` victim clip end (including a nonlethal assassination), the shared state enters `RECOVERING` and refills linearly to maximum over 30 server ticks (1.5 seconds at 20 TPS). A victim clip interrupted by another animation no longer delays recovery. A safety limit of 100 consecutive server ticks (5 seconds at 20 TPS) after the task ends releases the Posture lock even if the victim animation stalls or loops; it does not cancel the animation or shorten a live CE task. Unknown add-on animation types retain the task-based rule. Posture damage remains disabled until the refill completes; HP damage is not changed by this rule. Rejected neutralization and execution-start timeouts use the same refill. This is independent of normal regeneration and PvP wakeup settings.
- **PvP** (`PvpPostureEngine`): players have no Posture bar; their Epic Fight stamina is used instead, and only other players drain it. Hits use the mob attack formula on max stamina; parries, guards and Impact Guard charge the attacker per Impact (see `[pvp]` in the configuration reference). `EpicFightDefenseHooks` replaces Epic Fight's guard payment in PvP via `@WrapOperation`, never calling the native payment twice, and holds natural recovery for `regen_delay`. At zero stamina a `NEUTRALIZE` stun is applied unless Epic Fight already plays its own guard break; both are executable by Combat Evolution. The effective PvP switch (config and server `pvp`) and team friendly fire gate PvP Posture and player-versus-player executions and assassinations on both sides (`ExecutionRange`); the switch is synchronized to clients.
- **PvP wakeup:** `PvpPostureEngine` owns recovery only after a confirmed break. At the end of the break, or after a 100-tick ownership failsafe, it releases the recovery lock. If no CE execution was observed, stamina is raised to at least 30% of maximum once and additional EFPI PvP posture drains are blocked for 20 ticks. Native HP damage, stun, execution eligibility and skill costs are not disabled; during owned break/wakeup protection, the defender uses Epic Fight's native guard payment rather than EFPI's replacement. Failed neutralization and observed CE executions do not grant this refill. A pending hit cannot re-break the player before wakeup is processed. The failsafe does not cancel native animations.
- **States** are kept per entity in weak maps. A state that has fully regenerated and was never guard broken is dropped after one final sync.

### Execution range and targeting

CE normally uses 4.0 blocks for guard-break executions and 2.0 for assassinations. Both loader adapters use `ExecutionRangePolicy` (pure math), `ExecutionRange` (runtime bridge) and `compat/AssassinationTargetTolerance` (target acquisition) from common. Server checks remain authoritative.

- **Weapon factor:** `clamp((0.75 + colliderReach) / 1.80, 0.75, 1.50)`, where collider reach is the center-vector length plus the longest half extent from Epic Fight's serialized weapon collider. Missing or unreadable colliders use factor 1. Add-on weapons use the same calculation.
- **Ordinary PvE targets:** with range scaling enabled, measure the three-dimensional shortest distance from the executor's entity position (feet) to the target AABB, zero when inside. The allowed surface distance is the scaled range minus the reference half-width of 0.30 blocks, floored at zero. For ordinary execution this is `4.0 * weaponFactor * multiplier - 0.30`; for PvE assassination it is `2.5 * (1 + 0.60 * (weaponFactor - 1)) * multiplier - 0.30`, using the corresponding native CE base if different. Thus with a sword and multiplier 1 the surface thresholds are 3.70 and 2.20 blocks. At that multiplier the bounded weapon factors give 2.70–5.70 for execution and 1.825–2.95 for assassination. These thresholds do not grow with target width.
- **Exceptions:** multipart targets and targets with a custom CE execution anchor retain the legacy anchor-distance and capped width allowance (`clamp(width / 2 - 0.30, 0, 3.0)`) when scaling is enabled. PvP retains its existing distance scaling and native rear geometry. Do not infer a custom anchor from a mob ID or replace a third-party anchor with its full bounding box.
- **Switches:** `execution_range_scaling_enabled = false` disables weapon, multiplier, surface and size scaling as well as generic placement correction; PvE assassination still uses the 1.25× native base (normally 2.5 blocks) and the EFPI rear geometry. `execution_range_multiplier` is bounded to 0.5–2.0 and synchronized to clients. CE's `enabledExecution`, `enabledAssassination`, `executionItemBlacklist` and its final eligibility checks still apply.
- **PvE rear geometry:** use horizontal direction and target body yaw rather than head yaw. Entry is within 45°, with up to 60° for 15 ticks after a strict pass; grace is tied to the exact executor and target instances in separate logical-side weak identity registries. On the server, only full eligibility can arm grace. Widened-angle results do not renew it.
- **Acquisition:** native CE selection retains priority; EFPI can reject a selected ordinary mob outside its surface threshold. Assassination fallback allows 0.35 blocks of aim tolerance and checks obstruction by blocks and intervening entities. Custom CE anchors and multipart targets are native-selection only; the box-based fallback and target retention do not select them. Dedicated CE selectors can retain the same target for up to five ticks within 0.60 blocks of aim tolerance without renewing expiry through a held result. Legacy CE uses the shared near-miss fallback without target retention. The client HUD/key and server attempt paths share the policy, with version-dependent optional injections. Ordinary execution still relies on CE's native ray search; lock-on, custom anchors and multipart routes are not replaced by a general-purpose selector. Surface thresholds are eligibility limits, not a guarantee that every target within them is selectable.
- **PvP permissions:** server PvP, EFPI PvP Posture, team friendly-fire permission and the separate PvP assassination switch (for rear assassination only) remain authoritative. Forge CE 2.3.8.1 rejects players in its HUD eligibility request but not its actual attempt. The exact-version adapter reconciles a negative HUD reply by rechecking native selection, CE's assassination setting, patches, spectator/mode/skill state, native rear geometry and weapon/eligibility predicates, plus EFPI PvP permissions. The client HUD's legacy tick and dedicated assassination-icon rear checks also use the same range as the attempt, without double-scaling PvE geometry. The adapter does not replace actual execution or aimed-ID validation, add PvP aim tolerance, or override unknown CE versions. Placement and start-event cancellation remain later attempt-time checks.

### Execution positioning

The permitted distance and the final paired-animation position are separate. CE chooses the execution type and checks where the executor can stand; EFPI adjusts only the longitudinal offset passed to CE's position calculation for ordinary PvE targets using CE's built-in execution types, when scaling is enabled. For a nonzero longitudinal offset `x`:

```text
newX = sign(x) * max(0, abs(x) + targetWidth / 2 - 0.30)
```

A zero offset stays zero. Vertical and lateral offsets, rotation, animation type and duration are preserved. This is an AABB-width heuristic, not a model-contact or bone-based calculation. Dedicated execution types, including the golem's replacement type and add-on custom types, keep their own offsets. Custom anchors, multipart targets and PvP also retain their existing placement. CE continues to own the position search, standability checks and teleport. For generic placements only, EFPI rejects a CE-selected final destination more than 8 blocks from the executor's current position in three dimensions. It does not clamp that destination or retry an alternative: CE receives a failed placement result. This fixed limit is independent of the weapon and range multiplier; a valid surface-range check is not a guarantee of a valid final placement. Dedicated types, custom anchors, multipart targets, PvP and disabled range scaling are not subject to this new limit. The multiplier controls eligibility distance, not the magnitude of the placement correction.

### Native iron golem compatibility

`animation/GolemAnimations` registers four shared clips under `assets/epicfight_posture_integration/animmodels/animations/iron_golem/`: `neutralized`, `executed_full`, `executed_full2` and `assassination`. Both loaders package the same assets. These clips use the native Epic Fight iron golem armature, with bracing, ground contact, weight shifts and reduced late forward lean in the first normal execution.

The loader-specific golem mixins and `compat/golem/GolemExecutionSupport` add execution support to the native iron golem patch. Compatibility requires the expected entity and armature and all four valid clips. CE's attacker clip and timing are preserved; the matching victim clip is replaced. The dedicated type increases nonzero longitudinal separation by 0.40 blocks, preserving its sign and other offsets. It is not corrected a second time by the generic placement rule. Only CE's built-in types are rebuilt with a substituted victim clip and the 0.40 offset. Add-on types are never rebuilt: compatible golem clips preserve the original type, offset and metadata; an add-on reusing an incompatible humanoid clip must provide a golem clip to execute this target. The placement Mixin checks the actual CE type before the start event, movement and task creation, including the observed forced-execution overloads. The start event remains a Posture notification and cancellation stays CE-owned; EFPI does not treat a mutable event type as the task type. These hooks depend on CE call-site compatibility.

The golem-specific assassination method checks compatibility, absence of a mob attack target and CE's boss tag directly rather than calling an interface-super default method from a merged Mixin. This avoids the Forge dispatch failure observed in runtime tests. CE's outer assassination checks (protection, animation state, weapon, range and other eligibility) remain in place. Keep dedicated animation support separate from general distance/placement math; do not add entity-ID exceptions for ordinary size differences.

### Crash safety

- Every special-state renderer runs through `SpecialRenderGuard`: a failure is logged once, the PoseStack is restored, and that entity type renders normally (`SpecialRenderFailures`) until renderers are rebuilt.
- Event handlers and mixin hooks run through `HookGuard`, which logs each hook's first failure and skips it. Fatal JVM errors are never caught.
- Wrap any new render path or hook the same way: Epic Fight and Minecraft call them without catching exceptions.

### Networking

- **Protocol identifier:** `NetworkProtocol.VERSION` (currently `mod 3.4.0 or later`) identifies the network compatibility epoch on both loaders. NeoForge prints it on its mismatch screen; Forge's screen shows installed mod versions. Advance this identifier whenever the wire format or another synchronized contract (including Epic Fight animation registration) becomes incompatible. Compatible releases retain the same identifier; a future incompatible epoch is not accepted merely because its version number is higher.
- **Updating to 3.4.0:** update the server and every client together. The EFPI packet layout is unchanged from 3.3.0, but the four new golem clips change Epic Fight's synchronized animation registry. Mixed 3.3.x/3.4.0 connections are intentionally rejected by the network version check rather than proceeding with mismatched animation registries.
- **Server → client:** Posture state, server settings (blacklist, automatic compatibility, mod filters), server mod version, renderer scan request.
- **Client → server:** renderer scan report chunks, rescan request after a resource reload.
- **Version notice:** the client compares the server's mod version with its own and, if they differ, shows a translated chat line (`epicfight_posture_integration.server_version_mismatch`).

### Automatic compatibility

- **Model discovery:** vanilla `HumanoidModel`, `SpiderModel`, ModelPart, GeckoLib and Lionfish models are inspected on the client. Mobs that pass get a lightweight Epic Fight patch and a special-state renderer. Patches supplied by Epic Fight or other mods always take priority.
- **Dedicated servers:** a server cannot inspect models, so it asks an operator's client for a renderer report.
  - The report is tied to a server-issued nonce, sent in chunks below the 32767-byte serverbound limit, and validated before use (`RendererDiscoveryUpload`, `RendererDiscoveryShared`).
  - Approved results persist in `config/epicfight_posture_integration/cache/renderer-discovery.json` (`RendererDiscoveryStore`).
  - Conflicting reports from different operators disable the affected mob types.
- **Preparation versus activation:** a client awaiting its first authoritative settings may prepare an otherwise safe automatic patch at entity construction (`PostureConfigPolicy.canPreparePatch`). This avoids permanently missing a capability when saved mobs load before policy sync. Local opt-outs, explicit safety exclusions and multipart checks still apply; known policy denials are not bypassed. Combat, execution and special-rendering activation still require the effective policy. The first settings receipt logs an aggregate preparation count, reset on disconnect; no new network messages are required.
- **Exclusions:** `entities.entity_blacklist`, mod allow/deny policy and multipart safety (`AutomaticPatchSafety`) govern preparation/activation as above. Existing native or add-on patches retain priority.

### Diagnostics

| File (in `config/epicfight_posture_integration/cache/`) | Contents |
| --- | --- |
| `forge-diagnostics.tsv` / `neoforge-diagnostics.tsv` | Per entity type: renderer discovery, Posture eligibility and rejection reason, observed guard breaks and executions, installed mod versions. Rewritten each server session. |
| `forge-renderer-coverage.tsv` / `neoforge-renderer-coverage.tsv` | Final renderer registrations on the client. |

Neither file affects gameplay. For Posture outcomes on a dedicated server, read the server's report.

**Execution diagnostics (3.4.1):** detailed execution, guard-break control, animation, damage, effect and ride logs are off by default. Enable them on the relevant client/server JVM with `-Defpi.executionDiagnostics=true`. Existing narrower options `-Defpi.executionEffectDiagnostics=true` and `-Defpi.golemExecutionDiagnostics=true` remain supported. These switches only change diagnostic output; control and damage authorization remain active. Operators (permission level 2+) can still run `/efpi posture break` against a visible supported mob within 32 blocks, even with diagnostics disabled. Error and compatibility warning logs remain enabled.

**Assassination diagnostics:** opt in with the JVM argument `-Defpi.assassinationDiagnostics=true` (off by default). The normal JAR emits bounded `[EFPI ASSASSIN_DIAG]` traces and a client actionbar. `C`/`S` identify logical sides; `TARGET` and `CROSSHAIR_MATCH` describe target selection; `GEOMETRY` records distance, threshold, `metric=SURFACE` or `ANCHOR`, angle and effective limit; `CAN_ASSASSINATE`, `CAN_EXECUTE`, `ELIGIBILITY`, `REPLY`, `HUD` and `ATTEMPT`/`ATTEMPT_AIMED` show the later stages when available. `GRACE_OBSERVE`/`GRACE_CLEAR` report angle grace. Samples are rate-limited, and absent stages are not proof of failure. The actionbar reflects cached eligibility, not a fresh server check. For reports, reproduce with exact EF/CE versions and share the filtered diagnostic lines from `logs/latest.log`, not the complete log.

### Rig regression fixtures

Shared rig tests replay the `.rig.tsv` files in `common/src/test/resources/rig-fixtures/`. They cover accepted humanoids and unsafe structures that must stay rejected.

To capture a new model, start the client with `-Defpi.rigFixtureDirectory=<folder>`. Every GeckoLib, Lionfish or ModelPart rig prepared at runtime is then exported there. Review a capture before adding it as a fixture with its expected result.

## Configuration reference

**Server** – `config/epicfight_posture_integration/server.toml`

| Key | Default | Purpose |
| --- | --- | --- |
| `posture.attack_posture_damage_multiplier` | 1.0 | Posture damage from attacks |
| `posture.parry_posture_damage_multiplier` | 1.0 | Posture damage from parries |
| `posture.guard_posture_damage_enabled` | true | Paid normal guards and Impact Guard damage the attacker's Posture, with any weapon |
| `posture.guard_posture_damage_multiplier` | 0.25 | Normal guard damage relative to a parry |
| `posture.projectile_defense_posture_multiplier` | 0.0 | Parry/guard damage against projectiles, relative to melee |
| `posture.execution_range_scaling_enabled` | true | Enable weapon/multiplier and PvE surface/size scaling and generic placement (false = base ranges; PvE assassination normally remains 2.5 blocks) |
| `posture.execution_range_multiplier` | 1.0 | Execution/assassination range multiplier, 0.5–2.0 |
| `posture.parry_base_max_percent` | 22.0 | Parry damage against weak mobs (% of max Posture) |
| `posture.parry_base_min_percent` | 10.0 | Parry damage against strong mobs (% of max Posture) |
| `posture.posture_break_resistance_step` | 0.5 | Extra resistance per guard break |
| `posture.posture_break_resistance_max` | 2.0 | Resistance cap |
| `pvp.posture_enabled` | true | PvP Posture on Epic Fight stamina. Also requires `pvp=true` in `server.properties`; when off, players cannot execute or assassinate players |
| `pvp.assassination_enabled` | false | Allow rear assassinations between players |
| `pvp.max` | 100 | Scale of the per-Impact costs below: a cost of 100 equals the player's maximum stamina |
| `pvp.regen_delay` | 3 | Seconds before natural stamina recovery after PvP stamina loss |
| `pvp.hit_coefficient` | 0.50 | Hit drain coefficient (same formula as mob attacks) |
| `pvp.guard_attacker` / `pvp.guard_defender` | 2 / 5 | Normal guard cost per Impact for the attacker / defender |
| `pvp.impact_attacker` / `pvp.impact_defender` | 2 / 4 | Impact Guard cost per Impact for the attacker / defender |
| `pvp.parry_attacker` | 3 | Cost per Impact for a parried attacker |
| `pvp.armor_divisor` | 30 | Defender Stun Armor reduces hit and guard costs by `1 / (1 + armor / divisor)` |
| `pvp.guard_armor_max_reduction` | 0.40 | Maximum Stun Armor discount on guard costs only; 0 = no discount, 1 = uncapped. Direct hits retain the uncapped armor factor |
| `pvp.projectile_multiplier` | 0 | PvP costs for defended projectiles (0 = Epic Fight's normal guard cost) |
| `regeneration.delay_seconds` | 15.0 | Delay before regeneration |
| `regeneration.percent_per_second` | 2.0 | Regeneration rate (% of max Posture) |
| `entities.attack_posture_damage_multipliers` | `[]` | Per-mob attack multipliers, `"modid:mob=x"` |
| `entities.parry_posture_damage_multipliers` | `[]` | Per-mob parry multipliers |
| `entities.entity_blacklist` | `[]` | Mob types excluded from Posture and automatic patches |
| `compatibility.automatic_compatibility` | true | Automatic support for compatible mobs |
| `compatibility.resurrection_execution_compatibility` | true | Forge only: suppress Resurrection's execution entry point during confirmed, still-active EFPI-owned mob/PvP guard breaks; no effect on native-only breaks |
| `compatibility.mod_allowlist` | `[]` | Only these mods get automatic support (`[]` = all) |
| `compatibility.mod_denylist` | `[]` | These mods never get automatic support |

Existing `server.toml` values are preserved when updating. To adopt the 3.4.0 PvP balance, update the existing `[pvp]` values to the defaults above; the new guard cap is added automatically. With the new defaults, both guard types charge the attacker equally and Impact Guard costs the defender less than normal Guard. At any nonnegative Stun Armor, the minimum defender costs per Impact are 3 and 2.4 reference points respectively, both above the attacker's 2. This comparison excludes other stamina use and recovery and is not guaranteed with custom settings.

The TOML comments come from `PostureConfigDescriptions`, shared by both loaders.

**Client** – `config/epicfight_posture_integration/client.toml`: `hud.mob_health_bar_visibility` (`ALWAYS`, `DAMAGED_ONLY`, `HIDDEN`) and `sound.execution_sound_volume_multiplier` (default 0.7, range 0–1, 0 = mute; controls CE execution sounds and EFPI-added guard-break sounds, not native Epic Fight neutralize sounds). Both can also be changed from the in-game config screen. The existing sound key is retained to preserve saved values; there is no server sound setting.

## Releasing

1. Set `mod_version` in both `forge-1.20.1/gradle.properties` and `neoforge-1.21.1/gradle.properties`.
2. If the wire format or synchronized compatibility contract changed, update `NetworkProtocol.VERSION`. Check same-version joins and both directions of an incompatible-version connection.
3. Add the release to `CHANGELOG.md` and update the editions table if dependency ranges changed.
4. Make sure CI is green for both loaders.
5. Upload the Forge jar without a classifier (it bundles MixinExtras); `*-slim.jar` is only a build input.

## License

GPL-3.0-only. See [LICENSE](LICENSE).

### Native execution motion diagnostics (3.5.0)

Set the JVM option `-Defpi.executionMotionDiagnostics=true` on the integrated or dedicated server to record `EFPI MOTION` lines in `latest.log`. It is independent of the existing execution diagnostics flag. Only adopted CE tasks with confirmed start are observed; ordinary combat and denied starts do not create a trace. START is after native placement/playback, TICK is sampled at CE task tick entry (at most once per game time and 240 samples per task), and FINISH is at native finish entry. LIMIT/INVALIDATED are explicit incomplete observations. The trace reports registered clip IDs, actual clip/elapsed time, both entity positions and displacement from START, velocity, relative position, AABB, vanilla entity/body/head yaw, EF patch yaw and turning lock, and native ground/fluid flags.

These are observed world-space entity values, **not** a decoded action-coordinate track, ground-contact proof, or client camera/render measurement. A server entity yaw is only the server's received orientation. A trace neither changes gameplay nor certifies an animation for automatic compatibility. Use flat-ground and edge cases of the same weapon/type, with normal and large camera movement, and compare the server trace with video. No addon assets are copied or redistributed.
