# Changelog

Each release lists **Added**, **Changed**, **Fixed** and **Removed** items. A **Note** marks anything that requires action when updating.

## 3.4.1

**Note:** Update the server and clients together. Both editions use the final 3.4.1 version label. Existing settings are retained. The client sound-volume slider now also controls EFPI guard-break sounds.

### Added
- Mob guard breaks now play Epic Fight's neutralize sound when EFPI confirms the break. Bosses use the boss sound if their entity type is in `forge:bosses` or `c:bosses`, or their Epic Fight patch implements `BossPatch`; other mobs use the normal sound. The existing client `sound.execution_sound_volume_multiplier` (default 0.7, 0 = mute) also controls EFPI's additional guard-break sounds; the original Epic Fight neutralize sound is not changed. No server sound setting is added.
- Operator command `/efpi posture break` (permission level 2+) triggers a supported visible mob's regular guard-break path within 32 blocks, without HP damage.
- Shared, opt-in execution diagnostics for animation, damage, control, effects and riding: `-Defpi.executionDiagnostics=true`.

### Fixed
- Iron golem execution compatibility, including custom execution selection and native victim animation synchronization on both loaders.
- Compatibility with Epic Fight 20.15.3+ parry behavior and Ignis posture eligibility, including More Hitboxes admission.
- Prevented EFPI from repeatedly guard breaking a mob during an active execution or assassination.
- Improved protection from independently running victim attacks during EFPI-owned guard breaks and executions, including attributable damage, fresh attack starts, movement and audited attack-only sound, particle and entity spawning paths. Ordinary AI, boss phase transitions and unrelated effects are preserved where possible.
- Improved confirmed execution damage handling against native defenses, with bounded optional compatibility adapters for inspected Legendary Monsters and Cataclysm paths.
- Improved execution start observation, victim playback, riding/control cleanup and recovery from stale EFPI-owned state. Native CE tasks and unrelated ownership are not forcibly terminated.
- Optional Resurrection execution arbitration on Forge and NeoForge during confirmed active EFPI-owned guard breaks, while preserving CE/MEA selection, native-only breaks and Resurrection settings. Disable with `compatibility.resurrection_execution_compatibility = false`.

### Compatibility notes
- Additional execution animations retain their own sound design; EFPI does not replace missing CE-specific sounds in third-party animations.
- Third-party attack effects and defense adapters are intentionally bounded to proven owners and audited paths. Unknown or changed mod versions may retain some independent effects or defenses; complete suppression of all third-party behavior is not guaranteed.

## 3.4.0

**Note:** Existing PvP settings are preserved. To adopt the new balance, set `hit_coefficient = 0.5`, `impact_attacker = 2`, `impact_defender = 4`, `parry_attacker = 3`, `armor_divisor = 30` and `regen_delay = 3` under `[pvp]`. The new `guard_armor_max_reduction` option defaults to 0.40 and is added automatically. Forge requires Combat Evolution 2.3.6 or later within the 2.3 series; NeoForge's dependency range is unchanged. Update the server and every client to 3.4.0 together. EFPI's packet layout is unchanged, but Epic Fight's animation registry is not compatible with 3.3.0; the network compatibility identifier has been advanced to reject mixed-version connections.

### Added
- Iron golems now support Posture breaks, normal executions and rear assassination on Forge and NeoForge, with four shared native golem animations. The animations include improved bracing, ground contact and weight shifts, with less excessive forward lean during the first normal execution.
- `pvp.guard_armor_max_reduction` (default `0.40`): limits Stun Armor's reduction of normal Guard and Impact Guard stamina costs to 40%. Direct hits are not subject to this cap.

### Changed
- PvE rear assassinations use the mob's body direction on the horizontal plane instead of head direction. Entry is within 45°, with up to 60° for 15 ticks after a strict pass. The base distance increases from 2.0 to 2.5 blocks; weapon reach differences use 0.85–1.30x instead of 0.75–1.50x for PvE assassination.
- With range scaling enabled, normal executions and PvE assassinations against ordinary mobs measure distance to the hitbox rather than adding a width allowance to the center distance. At default settings a sword permits 3.70 blocks for a normal execution and 2.20 for an assassination, measured from the player's entity position to the hitbox. The same weapon and settings give the same threshold regardless of ordinary mob size. Custom execution anchors and multipart mobs retain their existing distance rules; native selection and eligibility still apply.
- Standard CE execution and assassination starting positions are adjusted automatically for mob width to reduce model overlap. Dedicated execution types, including the golem's, and add-on custom offsets are preserved. CE still chooses a valid standing position. Generic placements are rejected if the actual movement would exceed 8 blocks; dedicated placement rules are preserved. Turning off range scaling also disables this generic positioning adjustment; PvE assassination retains its increased base distance and rear-angle rules.
- Shared target selection on Forge and NeoForge is more forgiving: 0.35 blocks of aim tolerance, and on CE versions with a dedicated assassination selector up to five ticks of target retention within 0.60 blocks of tolerance. Legacy CE uses the near-miss fallback without target retention. Ordinary targets are filtered by their surface distance; targets with custom CE anchors or multipart geometry remain native-selection only. Fallback still checks obstructions and does not bypass CE's final eligibility checks.
- Reduced default PvP hit stamina damage (0.75 → 0.50) and parried-attacker cost (6 → 3 per Impact).
- Impact Guard now charges the attacker 2 instead of 3 per Impact, matching normal Guard; its defender cost is 4 instead of 3, still below normal Guard's 5.
- Increased the PvP Stun Armor divisor from 20 to 30 and reduced the recovery delay from 5 to 3 seconds.
- Mob Posture refills after a guard break, execution or assassination in 1.5 seconds instead of 3 seconds if the mob survives. The refill waits for the CE task and any remaining CE ExecutionHitAnimation victim clip to finish, with a five-second safety limit on additional waiting after the task. Other animation types retain the task-based rule. Posture damage can resume once the refill finishes.
- Mob Posture damage balance, native PvP rear geometry and native non-guard skill costs are unchanged.

### Fixed
- Keep mob facing stable during rotation-locked standard CE and EFPI golem/spider victim animations, including assassination. Preserve the confirmed server yaw and align client body/head rotation with native synchronized yaw; release protection when playback ends or changes. Player victims and unrelated custom execution clips are unaffected.
- Fixed a Forge-specific failure that prevented iron golem rear assassination even when distance and angle were valid. The golem's own eligibility conditions still apply.
- Iron golem executions validate the actual victim animation before movement and task creation. Compatible add-on golem clips retain their original execution type and metadata; incompatible humanoid-only custom types are refused rather than silently rewritten.
- Reduced flickering assassination prompts caused by client/server target and rear-angle state interfering with each other.
- Forge CE 2.3.8.1: corrected missing PvP rear-assassination prompts by reconciling server eligibility and using the same rear-distance scaling in the dedicated client HUD check as in actual attempts. PvP and friendly-fire restrictions remain in effect.
- Addressed missing Posture bars on saved automatic-compatibility mobs after world reload: safe client patches can be prepared before server settings arrive, but are not activated until allowed.
- PvP guard-break loops: a confirmed break now restores stamina to at least 30% once at wakeup, followed by 20 ticks of protection from additional EFPI PvP posture drains. HP damage, native stun and skill behavior remain unchanged; the defender pays Epic Fight's native guard costs during this protection. A 100-tick failsafe releases EFPI's owned-break lock without canceling the native animation. Failed neutralization and detected CE executions do not grant the recovery.

### Diagnostics
- Optional assassination diagnostics remain available with `-Defpi.assassinationDiagnostics=true`; they are off by default. See the developer README for usage.

## 3.3.0

**Note:** the network protocol changed. Update the server and every client together; new config keys are added to existing files automatically. Existing `server.toml` files keep their current `guard_posture_damage_enabled` value; set it to `true` to use the new default. PvP Posture is on by default on servers that allow PvP (`pvp=true` in `server.properties`); set `[pvp] posture_enabled = false` to keep the previous PvP behavior.

### Added
- PvP Posture (`[pvp] posture_enabled`, default `true`): a player's Epic Fight stamina is their Posture against other players. Hits drain the defender's stamina; parries, guards and Impact Guard drain the attacker's. At zero stamina the player is guard broken and can be executed with Combat Evolution's normal damage. Mob attacks never drain stamina this way.
- In PvP, a successful guard or Impact Guard costs a fixed amount per Impact instead of Epic Fight's growing guard cost, and natural stamina recovery waits 5 seconds after PvP stamina loss. Parries and other skills cost the same as before. All amounts are configurable in `[pvp]`.
- `[pvp] assassination_enabled` (default `false`) allows rear assassinations between players. Guard break executions and mob assassinations are not affected.
- Other players show health and stamina bars overhead while PvP Posture is active.
- Weapon-based execution range: guard break execution and back assassination ranges now depend on the held weapon's Epic Fight reach, so addon weapons are covered automatically. A sword keeps Combat Evolution's ranges (4 and 2 blocks); shorter and longer weapons scale between 0.75x and 1.5x, and large mobs get extra range. Client prompts use the same ranges.
- `posture.execution_range_scaling_enabled` (default `true`) switches this off to restore Combat Evolution's ranges; `posture.execution_range_multiplier` (default `1.0`, 0.5–2.0) scales both ranges. To disable executions or assassinations, use Combat Evolution's own settings.
- `posture.projectile_defense_posture_multiplier` (default `0.0`) scales Posture damage from parrying or guarding projectiles.
- A chat message after login when the server's mod version differs from the client's (English and Japanese).
- A warning in the log when `parry_base_min_percent` is higher than `parry_base_max_percent`.
- Links to the CurseForge page and the issue tracker in the mod list and on version mismatch screens.

### Changed
- Executions and assassinations between players now require PvP Posture, server PvP (`pvp=true`) and permission to hurt that player (team friendly fire). Otherwise their prompts are hidden and the actions are refused. Mobs are not affected.
- `guard_posture_damage_enabled` now defaults to `true`: successful normal guards damage the attacker's Posture (25% of a parry by default).
- Normal guards and Impact Guard now damage Posture with every weapon, including weapons that can parry (for example swords, longswords and tachis).
- Parrying or guarding a projectile no longer damages the shooter's Posture by default, so ranged mobs are not guard broken from a distance. Set the new multiplier to `1.0` for the previous behavior.
- Fully recovered mobs that were never guard broken are no longer tracked by the server. Their bar stays full, and guard break resistance is unaffected.
- A mob's guard break is now confirmed with Combat Evolution's own check, which also covers weapon-specific guard break animations.
- On NeoForge, a protocol mismatch now names the required mod version (`mod 3.3.0 or later`).
- Operator chat messages begin with `[Epic Fight Posture Integration]` and are shown in the operator's client language (English or Japanese).
- Forge and NeoForge share the Posture math, constants, network fields and the whole Posture flow (damage, guard breaks, executions, recovery) in one engine. Default balance and behavior are unchanged.

### Fixed
- A failure while drawing a guard broken mob (for example a GeckoLib model or a third-party render layer error) no longer crashes the game. That mob type falls back to normal rendering until resources are reloaded, and the error is logged once.
- An error inside a third-party render layer can no longer leave the render matrix stack unbalanced ("Pose stack not empty" crash).
- Errors in the Posture HUD or in server-side Posture hooks (damage, tick, parry, guard, execution start) are logged once and skipped instead of crashing.
- NeoForge now declares the supported GeckoLib range (4.5 to below 5); an incompatible GeckoLib is refused at startup instead of crashing during rendering.
- Operators on modpacks with many entity types could be disconnected by an oversized renderer report; reports are now split into chunks.
- NeoForge: players who start watching a mob during an execution now receive its Posture state.
- A reversed parry range no longer gives weak mobs less parry damage.
- Clients ignore malformed Posture updates.
- An unreadable renderer-discovery cache is kept as `renderer-discovery.json.bak` instead of being overwritten.

### Removed
- Unused legacy fields in the settings sync.

## 3.2.2

### Added
- `posture.guard_posture_damage_enabled` (default `false`) and `guard_posture_damage_multiplier` (default `0.25`): successful normal guards with weapons that cannot parry damage the attacker's Posture.

### Changed
- Compiled against Epic Fight 20.15.2 / Combat Evolution 2.3.6 (Forge) and Epic Fight 21.17.3.1 / Combat Evolution 2.3.3.1 (NeoForge).

## 3.2.1

**Note:** move entries from the experimental `client.toml` key `local_entity_blacklist` to `entities.entity_blacklist` in `server.toml`.

### Changed
- `entities.entity_blacklist` also stops client-side model inspection and patch preparation before server settings arrive. Client and server blacklists are combined.
- `automatic_compatibility = false` fully disables automatic patches on that installation; a server cannot override a client's local `false`.

### Fixed
- Craft of the Wild's Stone Talus could fail to spawn: multipart entities and their parts no longer receive automatic patches.
- An error in one mob's automatic registration or multipart check no longer breaks other registrations.

## 3.2.0

### Added
- Support for Epic Fight 20.15.1–20.15.x on Forge (20.15.0 is excluded).
- One diagnostics report per loader (`forge-diagnostics.tsv` / `neoforge-diagnostics.tsv`).
- Rig regression fixtures shared by both loaders, with optional capture of real models.

### Changed
- Dedicated servers apply new compatibility immediately to new and already-loaded mobs, without a restart.
- An operator's client requests a new renderer scan after a resource reload (e.g. F3+T).
- Reports from multiple operators are kept separately; conflicting results disable the affected mob types.
- Only the reporting operator receives a short chat notice, and only when something changed or failed.
- Unchanged reports skip the live refresh; only newly approved mob types are refreshed.

## 3.1.0

**Note:** custom multipliers are not migrated. Back up and regenerate `server.toml`.

### Added
- NeoForge 1.21.1 edition with Posture, HUD, guard breaks, executions and automatic compatibility.
- Separate global and per-mob multipliers for attack and parry Posture damage.

### Changed
- Forge and NeoForge share Posture logic and model conversion.
- Renderer discovery starts when a connected player is made operator.
- Base attack coefficient raised from 0.54 to 0.75; minimum parry damage raised from 8% to 10% (maximum stays 22%).
- Regeneration delay restarts on any actual Posture loss.
- JAR names include the loader and Minecraft version.

### Removed
- The maximum-Posture multiplier (fixed at 1.0).

Earlier releases are available in the repository's Git tags.
