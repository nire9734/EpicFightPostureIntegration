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
