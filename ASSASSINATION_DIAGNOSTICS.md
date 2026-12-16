# Assassination diagnostics (temporary branch)

Base: 3.3.1 / e1f4fc59744844f7fa119086a2b950dc366d46b4.
This build is not a release. Use it in place of the normal EFPI JAR, never alongside it.
It does not intentionally change target selection, rear-angle rules, distance, permission,
packets, or gameplay. It observes actual CE return values and EFPI's existing geometry.
The action bar is deliberately replaced every five ticks for this experiment.

## Reproduce

1. Use the same CE/EF versions and world as the original report. Install the matching diagnostic JAR.
2. Enter combat mode with a weapon; approach a non-boss, non-hostile-targeted mob from behind.
3. In the usual camera mode, move the crosshair slightly off and back onto the mob, vary distance,
   and move from directly behind toward the side. Reproduce a missing/flickering assassination icon.
4. Attempt assassination when the icon appears. Exit to the menu and save the log.
5. Share the filtered lines containing `[EFPI ASSASSIN_DIAG]` from logs/latest.log (not the full log).

## Fields

C/S = logical client/server. tick = player tick. Entity IDs are session-local numeric IDs.
LOOK = actual generic target search result and range; not necessarily assassination.
TARGET / CROSSHAIR_MATCH = actual CE dedicated assassination selection result (if present in that CE version).
GEOMETRY = distance to CE execution position, actual range, estimated horizontal rear angle,
actual EFPI angle limit (30/45 degrees; N/A when distance fails), result and body/head yaw.
CAN_ASSASSINATE / CAN_EXECUTE = native results, plus whether the mob has an attack target.
ELIGIBILITY / REPLY = server decision / received client decision.
HUD = actual crosshair, cached reply, requested target and icon flags.
ATTEMPT / ATTEMPT_AIMED = actual result of CE attempt.
A missing stage is unobserved, not a failure. Some stages are absent on older CE.
The rate limiter keeps latest samples in a bounded map and logs at most every 5 ticks per side/stage,
with a 20-tick heartbeat during repeated calls; very brief intermediate changes may be omitted.
The action bar reports cached server eligibility, not a fresh approval for the current aim.
No names, UUIDs, coordinates, IP addresses or file paths are written by these diagnostic lines.
Singleplayer is the intended first test. Multi-player stage samples are aggregated by logical side.
The Forge CE JAR from the user's environment was not available for direct bytecode validation;
the NeoForge CE 2.3.8 JAR and Forge CE public source informed the hook choices.
Do not merge this branch as-is. First analyze results, then make a minimal production fix.

## DIAG.2 — isolate rear-angle grace

The first Forge capture (EF 20.15.2 / CE 2.3.8.1) showed client 45-degree
geometry records but no observed server 45-degree records. At server tick 227,
geometry passed; at tick 232, a 35.43-degree angle was rejected against 30 degrees.
The adjacent client samples passed at 5.40 and 4.88 degrees. Server target search
also returned NONE repeatedly; that is a separate, still unmodified bottleneck.

Replace the shared equals-based WeakHashMap with separate client/server weak
reference-identity registries. Distinct equal-ID executors cannot borrow or clear
one another's grace. Existing 30/45 degrees, 10 ticks, full server eligibility
requirement, distance and target selection are unchanged.

New GRACE_OBSERVE samples report strict=true/false and age (0 = newly armed or
refreshed; -1 = no active grace). GRACE_CLEAR reports removal of a slot. GEOMETRY
continues to report the effective limit. Logs remain sampled, not full traces.
Repeat the same Husk test with diag2, aiming to observe server limit=45 after a
strict pass, and record the remaining TARGET NONE / rejection patterns. Compare
against the first capture without altering weapons, configs or camera conditions.
Runtime reproduction of the suspected old key collision is not established;
regression tests cover equal-but-distinct executor/target identities and expiry.

## DIAG.3 — Forge dedicated selection near-miss fallback

DIAG.2 runtime evidence: server tick 366 passed at 31.30/45 degrees with
strict=false age=5. Server tick 607 passed at 34.19/45 degrees. Server target
NONE still occurs even when client geometry passes (e.g. C222 / S213).
Keep DIAG.2 isolation. Change only Forge's observed dedicated CE selector.
Native selection wins. If absent, use a 0.25-block inflated AABB ray from the
player's eye, within the original 2-block reach to the actual box. Reject any
exact entity obstruction on the original ray; check the adjusted ray to the
actual surface against blocks and other pickable entities. Never add player
or multipart targets via fallback. Keep all final native CE eligibility,
rear geometry, execution-position and aimed-ID checks. No target caching.
Client overload reuses the same selector for non-entity aim, rejecting a
nearer block and preserving conflicting entity aim. Record source=NATIVE,
TOLERANCE or NONE for TARGET; MATCH/TOLERANCE/NONE for CROSSHAIR_MATCH.
No change to generic execution targeting or configured distance scaling.
NeoForge retains DIAG.2 behavior: the inspected NeoForge CE 2.3.8 uses a
different target path, and the current evidence is Forge-specific.
Both artifact versions are marked diag3. No CI optimization.

Test the same Husk, then a second mob between player and intended victim,
a solid wall and a miss beyond the tolerance. Verify no through-wall or
through-entity fallback, successful normal assassination, and native target
priority. Pure geometry tests do not replace world/runtime obstruction tests.

DIAG.3 build correction: Forge CI #49659260356 failed at compileJava because
its pinned CE dependency lacks getAssassinationTarget(Player). Keep both
optional runtime injection descriptors and call the same conservative fallback
directly from the non-entity client aim path. Exact hits remain excluded from
that fallback. No dependency bump and no changes to the DIAG.3 test protocol.

## DIAG.4 — combined usability experiment

DIAG.3 showed real tolerance selections and accepted server eligibility, but
the user's subjective improvement was only slight. Test a deliberately larger
combined change rather than attributing any benefit to one variable:

* Shared PvE rear geometry: 45-degree entry, 60-degree hold, 15 ticks since
  the last strict pass. Base distance multiplied by 1.25 (2.0 -> 2.5).
  Apply existing weapon/size/config scaling exactly once at the common PvE
  predicate, including dedicated HUD paths. PvP geometry and normal executions
  retain their previous rules.
* Forge dedicated selector: fixed 2.5-block eye-ray search, 0.35-block padded
  hitbox fallback, native target priority. An exact extended-range hit beyond
  CE's original 2 blocks can be selected if eligible and unobstructed; do not
  override a null native result for a nearer exact entity. Selection does not
  change CE's final distance-to-execution-position requirement.
* Five-tick target history, per logical side and executor reference identity.
  No refresh on held selection. Only the previous target, and only within a
  0.60-block near-miss padding; no arbitrary turn-away target retention.
  Recheck actual entity, range, block and entity obstructions. Clear on
  invalid geometry, failed server eligibility, conflicting aim or attempt.
  Native CE still checks full server eligibility and aimed target identity.
  Record source=HELD when a held selection is returned.
* NeoForge receives shared angle/distance changes, not Forge-specific dedicated
  selector/history. Its legacy target acquisition remains unchanged; effective
  reach can still be limited by that acquisition. Forge fallback search is
  capped at 2.5 blocks even if configured weapon/size scaling extends the final
  geometry further. No CI configuration changes.

Regression tests cover new angular and distance boundaries, expiry without
renewal, equal-but-distinct executor identity, and bounded padding.
Runtime tests must include an actual assassination with the key, near misses,
and a wall / intervening entity. In DIAG.3 the action itself was not recorded;
do not claim end-to-end safety or success before these are observed.

### DIAG.4-r2 — bounded weapon differences and matching acquisition

User requested consistent weapon-dependent search without the 3.75-block
standard-size greatsword/spear reach. Keep DIAG.4 angles, grace and padding.
PvE assassination uses 1 + 0.4 * (ordinaryWeaponFactor - 1), giving
0.90..1.20 (base 2.25..3.0 blocks for ordinary sized targets, multiplier 1).
Sword remains 2.5. Server multiplier and capped size allowance still apply;
3.0 is not a hard cap with nondefault configuration or large targets.
The same shared policy supplies final execution-position range and Forge
fallback acquisition, including held selection. Broad phase includes the
maximum size allowance, then individual candidates are range-checked.
Native selection retains priority and CE still owns final eligibility.
Older CE tryAssassinate getEntityLookedAt receives the standard-size
assassination weapon range instead of ordinary execution scaling; its
native selector is not replaced and does not get per-target size expansion.
Legacy HUD/key acquisition and native PvP geometry remain intact; native
legacy selection range can change because the target is not known yet.
Normal execution range and all unrelated systems remain unchanged.
DIAG.4 CI #49662010121 succeeded; r2 requires its own CI and runtime test.

## Release candidate 1 — approved tuning, shared implementation

DIAG.4-r2 CI #49665417596 passed. Forge runtime log 20261215-230732
confirmed 2.50 geometry, 45/60 degree window and HELD selections on both
logical sides; the user reports improved usability and approved these
settings. Keep the exact tuning and shared range policy unchanged.

Move AssassinationTargetTolerance and its tests to common. The dedicated
selector overloads delegate to the same shared code in both loader adapters.
For legacy CE (including NeoForge 2.3.8, inspected from the actual jar),
supplement a native miss in the assassination attempt and client HUD/key
generic lookups with the same bounded fallback and side-local history.
Keep the native target whenever present (including multipart/custom targets).
The legacy HUD also has lock-on and multipart routes before the generic
lookup; these remain CE-owned. Legacy CE's execution packet does not carry
an aimed ID and its eligibility request does not reselect the target:
strict parity with newer CE is not claimed. Dedicated-selector CE retains
its original normal execution lookup, and newer CE's aimed-ID checks are
not bypassed. No CE dependency changes.

Diagnostic logging/actionbar disabled by default; opt in with JVM option
-Defpi.assassinationDiagnostics=true (no space between -D and efpi).
The legacy generic client fallback may also supply the HUD's ordinary
execution candidate on a native miss; native server execution remains
unchanged. Full actual-assassination, wall/other-entity and NeoForge runtime
verification remain outstanding. RC1 stays on the diagnostic branch pending
its own CI and validation; release branch not yet moved.

## 3.3.1 integration

RC1 (16c5d21) CI #49671410911 completed successfully. NeoForge runtime
log 20261216-082113 confirmed RC1 loading with CE 2.3.8, EF 21.17.3.1,
successful world join/settings sync and normal save/exit. No fatal EFPI
exception was present; diagnostics were off, so action-level results cannot
be inferred from this log. The user reported improved usability and requested
integration into 3.3.1. Preserve the tested RC1 combat code and opt-in
diagnostics, restore release artifact versions and document the policy.
No CE dependency or protocol changes. Full per-weapon, obstruction and
action-level runtime coverage is not established by the supplied logs.

### Final weapon-distance tuning

At the user's request, increase the PvE assassination weapon weight from
0.40 to 0.60. The sword base remains 2.5 blocks. Standard-size targets at
multiplier 1 now use 2.125..3.25 blocks; greatsword and spear use 3.25.
Both loaders consume the same shared policy for fallback search and final
PvE geometry. Keep angles, tolerance, grace, ordinary execution, PvP
geometry, size bonus and multiplier rules unchanged. Updated shared
regression expectations; the new tuning needs its own CI and runtime check.
