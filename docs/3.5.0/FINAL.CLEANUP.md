# FINAL.CLEANUP — cumulative 3.5.0 audit and feature freeze

## Scope and evidence

- Audit base (unchanged 3.4.1): 1dc486f53a14292dfb1801abdad904df3c7ceab1.
- Audited 3.5.0 head: 5c63672b916a44822d64ddf0e7d8014022f52bbf.
- GitHub comparison: 26 commits ahead, zero behind; 127 changed files (73 main Java, 22 test paths, 21 stage documents and 11 other paths). All 127 current file contents retrieved at the fixed head. Focused static review of shared/loader integration, selection, source sets, dependencies, diagnostics and status contracts; not an independent line-by-line proof of all code.
- [CI 51879020459](https://github.com/nire9734/EpicFightPostureIntegration/actions/runs/51879020459): Forge Java 17 and NeoForge Java 21 build/tests and release JAR checks successful; Windows bootstrap successful; cross-loader report format check successful. This is evidence for the audited head only.
- Prior actual-game user observations: Forge WoM issues resolved; nine Dawn Day weapons work; correct incompatibility red text observed. Exact final-JAR matrix, dedicated server, NeoForge EF 21.18.0 parry and animation quality are not certified by these reports.

## Implementation status (do not equate compiled code with gameplay)

| Area | Current status / release boundary |
| --- | --- |
| Native input | Live common authority/policy/router, loader hooks; one revalidated pending normal intent (max 12 ticks), no rear buffering; no ordinary action replay. Suppression is scoped to execution rather than blanket right-click suppression. |
| Player heading | Live narrow veto of native automatic model-yaw release with exact native CE class, including external namespace, no camera sync override; server requires exact adopted task, client uses synchronized real clip and inaction. No general authored heading mirror or packet protocol. |
| Golem normal execution | Live native resolver decline + exact returned candidate identity; preserve higher priority and compatible pairs. Whole canonical pair replacement when needed, with executor layout and dedicated victim validation. Exact aliases, 14 existing external clip-pair entries, shared-victim registered metadata or agreeing semantic category/clip stem; no new weapon-ID list. |
| Position | Existing CE placement and EFPI destination/travel checks remain live; do not disable them. No full managed path, alternate terrain route or mid-task relocation is enabled. |
| Parry | Shared scoped receipt and native SHORT suppression, retaining knockback and other native behavior, including optional NeoForge 21.18.0 repel hooks. Actual runtime application still needs verification. |
| Registry and candidate matching | Bounded runtime registry inventory and diagnostics, observed pairs and structural candidate index; shadow assessment rather than replacing legacy posture admission. |
| Eligibility/cache/sync | Three-action decision contract and bounded shadow cache; sync serialization/receiver contract only. No new authority or registered eligibility transport, no new automatic posture bars. |
| Retarget & support | Detached clip and contact solvers, private singleplayer explicit preview/live render observation; no normal gameplay clip installation or general automatic grounding. |
| Pair/terrain/session | Reviewed-data algorithms and read-only observation adapter; no managed gameplay driver, provider clock/cancellation integration or automatic safe rerouting. |
| Existing systems | 3.4.1 inherited; do not replace existing recovery, damage guarantees, patch ownership, HUD, sounds or legacy posture behavior. Regression required, CI alone insufficient. |

See stage documents REGISTRY.1, MATCH.1–2, ELIGIBILITY-CACHE-SYNC, RETARGET.1–2, CONTACT.1–2, PAIR.1, TERRAIN.1–3/YAW, RUNTIME-PREVIEW, RUNTIME-YAW, INPUT.1–4, GOLEM-YAW.1, GOLEM-ADDON.1–2 and EF-DEPENDENCY.1 for technical history; historical version/status statements refer to those stages, not every later commit.

## Cleanup changes

1. NeoForge explicit shared-source allowlist omitted ExecutionSessionObservation.java (the only missing included path among the changed common Java and test paths in this comparison). Add it so the read-only adapter is compiled on both loaders. No runtime call, task registration or cancellation is added.
2. GolemExecutionSupport previously logged OBSERVED_PAIR even for inferred/default/alias selections, conflating provenance. Now emit one family reason before canonical validation: STANDARD_CATEGORY, NATIVE_ALIAS, OBSERVED_PAIR, INFERRED_SHARED_VICTIM, INFERRED_CATEGORY_CLIPS or DEFAULT_GREATSWORD with the family suffix. FALLBACK_APPLIED and placement outcome still report separate facts. Branch order, inferred family, fallback selection, placement and 14 exact pair entries are unmodified.
3. Bring README and final test plan up to date; distinguish unreleased candidate JARs, latest EF pins, baseline user observations and untested runtime. No new capability, dependency, asset, registry key, config or network packet.

## Risks / deferral decisions

- Client input/heading relies on exact CE clip class + inaction (client cannot inspect server task); standalone external clips with these same semantics can qualify locally, but server confirms actual task. Subclasses with unknown motion semantics remain outside this narrow guard. Dedicated-server and optional addon regression required, not broad suppression.
- Golem whole-pair fallback trades custom player choreography for a known compatible pair only after native decline; no arbitrary victim substitution. Unknown/conflicting semantic families remain unsupported. Maintain 14 exact entries, do not grow table without evidence. Shared-victim registry read is a rare selection-path scan without persistent cache or per-tick skeleton analysis. Measure first if large modpacks show a real cost.
- Registry/catalogue must distinguish reusable provider assets, model proof and safe paired playback. Similarity or name alone cannot grant support; missing proof remains unknown. Spider/dragon and cross-provider general gameplay expansion should follow reviewed model/contact/clock/task integration, not be presented as in this release.
- Complex terrain and airborne/carrying phases require verified full paths and native cancellation/cleanup semantics. No unsafe teleport/float or unconditional AI/rotation rewrite.
- Existing asset access is through registered animations; no new animation data files changed in this comparison. No copied external assets.
- No large renaming/package moves, dormant algorithm deletion, general error expansion or speculative performance rewrite during feature freeze; preserve reviewed foundations and minimize regression risk.

## Next gates

1. CI on cleanup head, all three jobs; do not reuse baseline CI as certification.
2. Execute [FINAL.1 test plan](FINAL.1-TEST-PLAN.md) on both current pins (Forge 20.15.5 / CE 2.3.8.1; NeoForge 21.18.0 / CE 2.3.8). Core EF+CE only first, then representative optional addons and old supported EF smoke tests. Confirm dedicated server and remote observer, player/target abnormal exit, 3.4.1 regressions and actual input/yaw/parry/placement outcomes. Record logs and brief videos when useful.
3. Independently review gameplay-critical changes and resolve only demonstrated release-blocking issues. Unfinished managed runtime requirements remain explicitly deferred unless the author decides they are mandatory for 3.5.0. No permission to release, merge main or publish CurseForge artifacts is inferred from this audit.

No main or 3.4.1 modification. No release.
