# 3.5.0 actual-game evidence collection / regression gate

Baseline RUNTIME.3–4: 333b84d3624e376d478474664d3c42cf24f28cc7.
CI 50914520716 completed successfully. This plan is NOT a certification of new coverage.

## Versions

- Forge 1.20.1: Epic Fight 20.15.4, Combat Evolution 2.3.8.1.
- NeoForge 1.21.1: Epic Fight 21.17.3.1, Combat Evolution 2.3.8.
- Start with only EF, CE and the current EFPI 3.5.0 CI JAR plus required platform dependencies.
- Optional addons are later test variants, not mandatory requirements.

## Commands and log evidence

1. In private singleplayer, spawn a target with a ready EF patch. Use
   `/efpi_animation_audit @e[type=minecraft:zombie,sort=nearest,limit=1]`
   (change entity type to the actual target). Requires player/operator permission 2,
   a living Mob within 32 blocks in the same level. Server log EFPI-ANIM-AUDIT contains
   both armature fingerprints, actual distinct neutralize/current playback, registry
   revision, each action's shortlist status/reason and stable choice digest, pair ID,
   plain source clip digest and a bounded detached conversion result. At most three
   candidates listed and one conversion per action. This is not an eligibility verdict
   for legacy posture; missing model/provider review is explicitly UNKNOWN_MODEL.
2. Look directly at an idle target. `/efpi_preview live_original` arms a native
   baseline draw observation. Perform actual guard break and normal execution, or
   rear assassination separately. Capture the screen/video around each action.
   `/efpi_preview stop` ends the session and emits per-clip sample summaries.
3. Repeat on the same Mob, weapon and level, using `/efpi_preview live_auto`.
   Both 60 s sessions track native base-player clips for registered guard and CE
   victim roles (including a distinct neutralize of that patch). Registry identity,
   actual playback identity and target ownership must match; no alternate clip is
   installed or started. Plain clips prepared at most once per session, 8 clips
   and 200,000 keys total. Native baseline, unchanged bind, failed conversion,
   renamed tracks or unsupported channels retain native sampling. Explicit
   `/efpi_preview live <id>` remains available for an individual clip.
4. Look for [EFPI-ANIM-TRIAL] prepared/draw/summary in latest.log. A draw with
   RETARGET_PREVIEW confirms actual EF raw-pose replacement, NATIVE confirms a
   baseline/fallback. A command return without a draw is NOT proof of rendering.
   Samples are draw counts, not unique animation frames; timeMin/timeMax are
   observed coverage, not event times. No network packet, mutation or certification.
5. Independently compare candidate assets using the existing auto_guard,
   auto_execution, auto_assassination commands. These preview only a victim clip;
   source and target support geometry and the executor contact path are not proven.

## Minimum first pass (both loaders)

| Target | Expected verification |
|---|---|
| Zombie or Skeleton | native baseline, guard, execution, rear assassination, damage and post-action attack |
| Enderman or tall humanoid | independent candidate IDs, actual native clip, transformed visual if safe, no false eligibility |
| Vex | flight/ground distinction; no forced contact |
| Iron Golem | legacy guard, two normal variants where available, rear assassination, correct cleanup |
| Non-humanoid lacking compatible assets | no new posture authorization; record candidate reasons |
| One automatic compatibility mod Mob | compare native vs transformed draw and source/target armature digests |

Use the existing /efpi posture break debug command if needed on an eligible target.
For two runs on an identical mob, resummon/reset it as needed, keep the same weapon,
camera position and flat terrain, and do not compare unlike clip IDs.

## Terrain / yaw / abnormal exits

Use -Defpi.executionMotionDiagnostics=true on the server. Compare flat terrain,
cliff/edge, step, slab, low ceiling, wall and liquid. Distinguish existing native
placement refusal from genuinely unsafe complete pair path. Do not require all
spaces to accept an execution; no unsupported path is to be forced.
With the same CE clip, swing camera yaw during playback in both first and third
person; compare model heading, weapon direction, paired contact and ordinary attack
after completion. On a dedicated server with one observing client, test normal
playback, damage, disconnect/reconnect and dimension change, target loss, resource
reload and absence of private singleplayer preview on multiplayer.

Regression on actual 3.4.1 features: Iron Golem; Ignis including phases; EF parry;
no repeated break during execution; Resurrection coexistence (optional);
damage guarantee/suppression, proprietary Mob attack/motion/effect suppression,
riding/grab cleanup; Legendary Monsters and Cataclysm; sound selector/volume;
debugging and posture HUD. Check MEA absent first, optional addon matrix later.

## Acceptance and remaining implementation

This iteration adds bounded diagnostic and native playback comparison integration.
It does not enable a new automatically selected gameplay clip, install a real
eligibility catalogue, register the eligibility transport, apply support correction
without mesh/material anchors, apply coordinated root/terrain motion, or cancel an
arbitrary CE native task. Those requirements cannot be certified from a green build,
a skeleton hash, or visual samples alone. The existing pair/terrain/session/heading
and sync algorithms remain separate until actual provider clock, contact, movement,
lifecycle and client/server evidence is available. Do not present them as completed
runtime features. No change to normal posture or existing add-on patches.

First evidence needed: latest.log and short baseline/transformed comparisons for
one standard humanoid and one tall auto-compatible Mob on each loader. If a custom
model is involved, give exact mod/version; request a specific model/mesh source only
if the log identifies it as necessary. Use observed registered clip IDs to choose
the next contact/pair asset for review. Do not redistribute external asset bytes.
