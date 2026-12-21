"""Verify packaged mixin classes and FIX.7 runtime metadata; print actual JAR hashes."""
import hashlib
import json
import pathlib
import sys
import tomllib
import xml.etree.ElementTree as ET
import zipfile

loader, jar = sys.argv[1:3]
jar = pathlib.Path(jar)
root = pathlib.Path(__file__).resolve().parents[1]
edition = "forge-1.20.1" if loader == "forge" else "neoforge-1.21.1"
properties = dict(line.split("=", 1) for line in (root / edition / "gradle.properties").read_text().splitlines()
                  if "=" in line and not line.lstrip().startswith("#"))
version = properties["mod_version"].strip()
expected_name = f"epicfight-posture-integration-{edition}-{version}.jar"
assert jar.name == expected_name, (jar.name, expected_name)
print("Release JAR filename:", expected_name)
print("JAR SHA256:", hashlib.sha256(jar.read_bytes()).hexdigest(), jar.name)
with zipfile.ZipFile(jar) as z:
    names = set(z.namelist())
    metadata_path = "META-INF/mods.toml" if loader == "forge" else "META-INF/neoforge.mods.toml"
    metadata = tomllib.loads(z.read(metadata_path).decode("utf-8"))
    mod = next(m for m in metadata["mods"] if m["modId"] == properties["mod_id"].strip())
    assert mod["version"] == version, (mod["version"], version)
    print("Packaged mod version:", version)
    config_name = ("epicfight_posture_integration.mixins.json" if loader == "forge"
                   else "epicfight_posture_integration_neoforge.mixins.json")
    config = json.loads(z.read(config_name))
    prefix = config["package"].replace(".", "/") + "/"
    mixins = [*config.get("mixins", []), *config.get("client", []), *config.get("server", [])]
    for mixin in mixins:
        assert prefix + mixin.replace(".", "/") + ".class" in names, mixin
    print("Packaged mixins:", len(mixins), "/", len(mixins))
    # 3.4.1 control/diagnostics resources must be present on both loaders.
    rules = ("attack_effect_candidates.txt", "attack_goal_starts.txt",
             "attack_visual_spawns.txt", "attack_late_owner_spawns.txt",
             "attack_helper_particles.txt", "attack_particles.txt")
    resource_root = pathlib.Path(__file__).resolve().parents[1] / "common/src/main/resources/efpi"
    for filename in rules:
        packaged = z.read("efpi/" + filename)
        assert packaged == (resource_root / filename).read_bytes(), ("rule content mismatch", filename)
        rows = [line for line in packaged.decode("utf-8").splitlines()
                if line.strip() and not line.lstrip().startswith("#")]
        assert rows, ("empty attack rules", filename)
    for cls in ("ExecutionDiagnostics", "ExecutionDamageTracker", "ExecutionTaskState",
                "ExecutionVictimProtection", "ExecutionVictimWindow", "GuardBreakControlWindow",
                "ExecutionIndependentActions", "ExecutionEffectRules", "ExecutionGoalStartRules",
                "ExecutionRideSafety", "PostureDebugCommands", "client/ClientExecutionProtection",
                "GuardBreakSoundBatch", "GuardBreakSounds"):
        assert "dev/nire9734/epicfightposture/" + cls + ".class" in names, cls
    print("3.4.1 control classes and six attack rule resources packaged")
    sound_path = "assets/epicfight_posture_integration/sounds.json"
    sounds = json.loads(z.read(sound_path))
    for kind in ("mobs", "bosses"):
        alias = sounds["sfx.guard_break_" + kind]
        assert alias["sounds"] == [{"name": "epicfight:sfx.neutralize_" + kind, "type": "event"}]
    assert not any(n.startswith("assets/epicfight_posture_integration/sounds/") for n in names), "unexpected bundled audio"
    print("EFPI guard-break sound aliases packaged; no audio copied")
    assert "GuardBreakSoundObservationMixin" in mixins
    assert "ExecutionYawProtectionMixin" in mixins
    assert "dev/nire9734/epicfightposture/ExecutionYawLease.class" in names
    assert "dev/nire9734/epicfightposture/ExecutionYawProtection.class" in names
    assert not any("GolemRotationDiagnostics" in name or "GolemLivingRotationDiagnosticsMixin" in name
                   or "GolemMobRotationDiagnosticsMixin" in name or "GolemEntityRotationDiagnosticsMixin" in name
                   for name in names), "temporary rotation diagnostics in candidate package"
    assert not any("RotationDiagnosticsMixin" in mixin for mixin in mixins)
    print("Execution yaw protection packaged; temporary rotation diagnostics absent")
    if loader == "forge":
        assert "HealthDataCommitMixin" in mixins
        refmap = json.loads(z.read(config["refmap"]))
        relevant = {}

        def visit(value):
            if isinstance(value, dict):
                for key, child in value.items():
                    if key.endswith(("LivingEntityDamageObservationMixin", "PlayerDamageObservationMixin",
                                     "HealthDataCommitMixin")):
                        relevant.setdefault(key, {}).update(child)
                    else:
                        visit(child)

        visit(refmap)
        print("Damage observation refmap:", json.dumps(relevant, sort_keys=True))
        assert any(k.endswith("HealthDataCommitMixin") for k in relevant), "missing HEALTH commit refmap"
        srg_path = pathlib.Path(sys.argv[3])
        assert srg_path.is_file(), "missing Forge SRG boundary evidence"
        contract = json.loads(srg_path.read_text())
        entries = json.dumps(relevant)
        for name in ("health", "forward", "store", "item"):
            assert contract[name] in entries, ("missing native remap", name, contract[name])
    else:
        at = z.read("META-INF/accesstransformer.cfg").decode()
        assert "PoseStack$Pose trustedNormals" in at
        assert "NeoForgeExecutionRangeMixin" in mixins
        assert ("dev/nire9734/epicfightposture/neoforge/compat/NeoForgeRigContract.class" in names)
        print("NeoForge AT and rig contract packaged")

tests = jar.resolve().parent.parent / "test-results" / "test"
suites = [ET.parse(path).getroot() for path in sorted(tests.glob("TEST-*.xml"))]
assert suites, "missing JUnit XML"
totals = {k: sum(int(s.attrib.get(k, "0")) for s in suites)
          for k in ("tests", "failures", "errors", "skipped")}
assert totals["failures"] == 0 and totals["errors"] == 0
suite_names = {s.attrib.get("name", "") for s in suites}
for expected in ("GolemAttackerRigPolicyTest", "GolemCategoryFallbackPolicyTest",
                 "GuardBreakControlWindowTest", "PostureEngineTest"):
    assert any(name.endswith("." + expected) for name in suite_names), ("missing regression suite", expected)
print("JUnit totals:", totals)
for suite in suites:
    name = suite.attrib.get("name", "")
    if any(name.endswith(x) for x in ("NeutralizeWatchdogTest", "ForgeDamageObservationTest",
                                      "RendererDiscoveryReportProcessorTest", "NeoForgeRigContractTest",
                                      "PostureEngineTest")):
        print("FIX.7 regression suite:", name, {k: suite.attrib.get(k) for k in totals})
