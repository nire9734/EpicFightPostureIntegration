# RUNTIME.5 — actual basic posture admission (native auto-humanoid subset)

Base: 03ad04710e0c6a5d7cb230fec07abfe0b8b16d2e (RUNTIME.4 CI 51926243011 successful).

Both server hosts now apply the shared three-action gate **only to EFPI-owned automatic humanoid patches**, after the existing preflight and model/patch adoption checks. Explicit spider/golem and third-party native patch contracts are unchanged. The result actually gates posture accumulation and its synchronized HUD, not just diagnostics.

- Guard: the patch's actual EF BIPED_COMMON_NEUTRALIZED accessor must be registered and inspected.
- Normal/rear: independent choices from the registered CE stock native Type objects (the supported CE 2.3.8.1/2.3.8 APIs). Do not infer from names, weapon categories, or a victim clip alone. Require the original attacker/victim classes, valid registered pair metadata, actual registered clip identity, readable bounded plain TRS tracks and applicable source bind.
- Compare the source and actual target bind; exact valid authored binds or the same-name/parent/local-axis contract already used by runtime visual adaptation are admitted. Unknown tracks, different axes, missing joints or invalid geometry do not qualify. The executor's canonical Biped bind is checked independently. This is evidence of an existing native playback path, not a new physical/contact guarantee. No conversion-only preview can promote an unknown skeleton.
- The three choices are *coverage witnesses*, not replacements for CE's actual resolver. Existing custom weapon, alternate pair, safety, terrain, posture and session logic remain in control. No new provider callbacks, extra asset registrations, client assertions, or asset redistribution.
- Store the result and per-action failure in a bounded LRU (512 bind-fingerprint/guard-ID entries), isolated from growing observed-pair inventory. Armature profiles use the existing weak cache. Stock candidates inspect once per resource generation and deduplicate native Type identities. Registry clear/rebuild on server stop/reload invalidates the baseline. A missing inventory is pending, not a positive result.
- Coverage TSV reports AUTO_ANIMATION_INVENTORY_PENDING, AUTO_GUARD_BREAK_UNAVAILABLE, AUTO_EXECUTION_UNAVAILABLE, AUTO_ASSASSINATION_UNAVAILABLE, or AUTO_ANIMATION_BIND_INCOMPATIBLE. Existing native patch verdicts remain unchanged. No per-tick clip parsing.
- Not implemented here: promotion of arbitrary reusable third-party pairs, new non-humanoid auto adoption, full retarget/contact/player-pair safety certification, or new type dispatch. Their proof and runtime execution path must be established before promotion. Runtime weapon/terrain refusal remains independent of posture eligibility.

Test: check existing Forge/NeoForge auto-humanoid targets receive posture/HUD and all three actions can be performed using normal CE weapons; compare standard and dimension-modified models; verify existing native and explicit spider/golem paths remain unchanged; check coverage TSV for excluded targets and reload/MP behavior. CI required; actual game testing is not replaced by unit tests.

Local Java 17 source/target smoke run: all seven new test methods passed. The startup/reload log prints the bounded admitted candidate identities; the explicit audit shows cached per-action witnesses and failures when present.
