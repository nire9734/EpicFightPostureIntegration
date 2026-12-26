# RUNTIME.1A — automatic guarded visual dimension correction

Baseline 643563947bdba011a14694dc50ca73a9a069f9b5, CI 51881209522 successful. The author chose to pursue the original full 3.5.0 runtime scope; this supersedes the audit's freeze recommendation, not its evidence boundaries.

Dedicated servers may attach canonical BIPED while the client discovers a model-specific armature. This stage corrects only the existing canonical guard-break draw, not novel model eligibility or server playback. Both loaders use the existing patched renderer/raw pose hooks.

- Exact EFPI lightweight humanoid patch, valid renderer override and UUID-matching server broken state; exact active (not link/ended) registered BIPED neutralize and patch's own neutralize. Other patches, clips and actions stay native.
- Same joint names/parents/bind axes/root bind, no extra joints, complete track mapping and valid plain source transform. The existing RetargetPlan determines per-part length ratios. Only measured local translation is adjusted (0.5–2 ratio and at most 0.15 local animation units of correction). Rotations, scale, root and helper tracks, native timing/events and collision remain native. Smooth fade at clip ends. Missing/unsupported data returns native. This is NOT IK or full retargeted gameplay.
- Source clip inspection is capped at 8192 keys. 128 model-fingerprint entries including negative results, weak armature profile cache capped at 1024, four new target analysis/preparation units per game tick. Renderer reload, logout and changing source identity invalidate the cache.
- Explicit preview commands take precedence. No changed network protocol, posture gate, task or external assets. Opt-out for comparison: client JVM `-Defpi.disableGuardBreakVisualRetarget=true`. Log `-Defpi.guardBreakVisualRetargetDiagnostics=true` reports AUTO_VISUAL/NATIVE model preparation and actual draw confirmation; preparation alone is not proof of rendering.

## Validation

Pure tests cover bounded segment adjustment, native fallback, axes and boundary fades. Dependency-backed test checks real EF Pose boundary (unchanged original/root/rotation/scale and missing track fallback). CI required. Both provided EF jars expose Pose constructor/map and the relevant animation/patch signatures. On each loader run a known automatic humanoid with distinguishable bind geometry, break posture without any preview command, capture log/video with diagnostics and compare with disable flag. Exact/no meaningful measured translation can legitimately remain native. Check ordinary native mob, explicit preview, reload, dedicated observer and attack recovery. No actual in-game execution or correction has yet been verified by the developer.

## Remaining runtime work

RUNTIME.1B: actual server-owned model/provider proof and selected action binding, full clip/joint transformation and playback connection. RUNTIME.2: actual support anchors/phases, contact/IK. RUNTIME.3–4: paired contact and verified native root path/terrain integration. RUNTIME.5–6: three-action eligibility authorization, server/client sync and cache verification. FINAL: both loaders, runtime regression and independent audit. Do not promote unverified models, force new animations, cancel arbitrary CE tasks or claim general spider/dragon support. No main/3.4.1/release changes.
