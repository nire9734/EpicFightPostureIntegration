# RUNTIME — in-game render-only comparison

Private singleplayer only; use an idle, living Mob with an EF patch and look directly at it. The command is client-side, not a CE execution or posture command.

- `/efpi_preview auto_guard`: independently rank declared EF/EFPI guard-break roles.
- `/efpi_preview auto_execution`: rank registered CE normal-execution pairs against target and local player armatures; show the victim clip only.
- `/efpi_preview auto_assassination`: the same for registered CE assassination pairs.
- `/efpi_preview transformed epicfight:biped/skill/guard_break1`: explicit registered clip, converted to target armature.
- `/efpi_preview original epicfight:biped/skill/guard_break1`: unconverted local-channel comparison, only if all original tracks exist on target.
- `/efpi_preview stop`: immediately return to normal render sampling.

Examples of other installed assets: `epicfight:enderman/neutralized`, `combat_evolution:biped/skill/execution/executed_full`, `combat_evolution:biped/skill/execution/assassination`. Availability depends on live registration, not just asset file names.

Auto search uses a transient, incomplete local inventory and the same structural/candidate-index machinery as the server. It accepts a maximum 64 CE pairs per selected role, 64 inspected clips, 200,000 total keys and 8 shortlisted victim IDs. Observed dynamic provider pairs are server-owned and not imported by this command; a manual clip ID can preview an installed addon asset. No network payloads or registry modifications. A detached EF AnimationClip is sampled into a fresh Pose at the ordinary patched renderer's getPose call; native joint-transform/render handling still runs. The native animator is sampled normally and never changed. No damage, AI, task, body position, animation event, camera, posture eligibility or protection changes.

One preview at a time, up to 20 seconds, terminates on time expiry, invalid/departed target, inaction, private-world loss, logout or detected clip replacement. Stop is manual too. A "Preview draw confirmed" message indicates the renderer hook actually ran for the chosen entity. A successful command without that message is NOT a successful render; a custom renderer or different EF build may bypass this optional hook. The original-channel mode displays the uncorrected channels on the target bind rig, not the original source mesh. Raw root movement is visual only, not actual entity displacement. These comparisons do not establish contact, joint limits, paired animation, ground support or safe runtime behavior; no converted assets are promoted to gameplay eligibility.

CI includes an actual EF Pose sampling fixture using the installed biped guard-break and enderman bind geometry. In-game checks remain: both loaders, target and original/transformed clip comparison, independent role selection, ordinary playback restoration, unknown/incompatible rig rejection, resource replacement, disconnect, dedicated server startup (no client class loads). Contact correction requires actual source/target support-surface evidence and physical motion remains unverified. No new hard dependency.


## RUNTIME.3–4: actual playback observation and corrected contact sampling

`/efpi_preview live <registered-victim-clip-ID>` arms a **single targeted Mob and clip** for 60 seconds in a private singleplayer world. Start with an idle patched Mob, then perform the actual normal guard-break/execution/assassination action. The clip must be a declared guard asset or the victim side of a registered CE type and have changed bind geometry but unchanged animated joint names. The trial does not select or start an alternate clip; a different actual animation, same bind geometry, an unsupported transform or a link animation retains native sampling. A “Live draw confirmed” message confirms a raw sample was substituted, not that visual quality is certified. Stop/logout clears both preview modes.

Both supplied EF builds use DynamicAnimation.getPoseByTime -> getRawPose -> modifyPose; the client animator composes base and composite layers. The optional raw hook runs only inside the exact renderer sampling scope, checks the exact registered object and active animation player, samples the detached conversion at EF's actual time, and leaves modifyPose, layer composition and native gameplay state in place. It does not modify registered clips, events, hitboxes, pair displacement, native collision/root motion, damage, or eligibility. No effect in ordinary play or multiplayer. Native rendering paths that do not traverse either hook are not confirmed by this trial.

ContactPoseOverlay now consumes a successful ContactCorrection solver result bound to the exact converted clip and target skeleton. Its root model-space vector is converted to bind-local translation; hinge corrections follow EF's inverse quaternion storage convention. It samples a fresh detached EF Pose, including previously unanimated support hinges, without editing source keys. Synthetic root/hinge and stale-curve rejection tests exercise the actual EF pose boundary. No unreviewed mesh or guessed contact phases are applied to live trials: a trusted source/target surface, material anchor mapping, support phases, pair validation and real-game observation are still required. The adapter is intentionally not an automatic gameplay correction or eligibility certificate.

Next gate: Forge and NeoForge CI, then private singleplayer native-vs-live comparison and draw confirmation, followed by reviewed contact data for representative targets. Preserve existing eligibility until all three roles can be safely proven on server-owned evidence. No release or integration implied.
