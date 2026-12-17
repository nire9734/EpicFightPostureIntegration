"""Trace the actual Forge dependency bytecode, in official and SRG namespaces."""
import json
import pathlib
import re
import sys

root = pathlib.Path(sys.argv[1])
srg = "--srg" in sys.argv[2:]
accessor = "Lnet/minecraft/network/syncher/EntityDataAccessor;"
data = "net/minecraft/network/syncher/SynchedEntityData"
item_owner = data + "$DataItem"
two = "(" + accessor + "Ljava/lang/Object;)V"
three = "(" + accessor + "Ljava/lang/Object;Z)V"


def methods(cls):
    text = (root / (cls + ".javap")).read_text()
    return re.split(r"\n(?=  \S.*\([^\n]*\);\s*\n    descriptor:)", text)


def one(cls, desc, name):
    found = [m for m in methods(cls) if f"descriptor: {desc}\n" in m
             and re.search(r"\b" + re.escape(name) + r"\(", m.splitlines()[0] if m.splitlines() else "")]
    assert len(found) == 1, (cls, desc, name, len(found))
    print(found[0])
    return found[0]


def invoke(method, owner, descriptor):
    prefix = re.escape(owner) + r"\." if owner else ""
    matches = list(re.finditer(r"invokevirtual[^\n]*// Method " + prefix
                              + r"([A-Za-z0-9_$]+):" + re.escape(descriptor), method))
    assert len(matches) == 1, (owner, descriptor, len(matches))
    return matches[0]


health_name = "m_21153_" if srg else "setHealth"
health = one("LivingEntity", "(F)V", health_name)
health_field = "f_20961_" if srg else "DATA_HEALTH_ID"
assert re.search(r"getstatic[^\n]*Field " + health_field + ":" + re.escape(accessor), health)
forward_name = invoke(health, data, two).group(1)
for cls in ["LivingEntity", "Player"]:
    hurt = one(cls, "(Lnet/minecraft/world/damagesource/DamageSource;F)V", "m_6475_" if srg else "actuallyHurt")
    # javap omits owner for a self-class constant-pool Methodref.
    assert len(
        re.findall(r"invokevirtual[^\n]*// Method (?:net/minecraft/world/entity/(?:player/)?(?:LivingEntity|Player)\.)?"
                   + health_name + r":\(F\)V", hurt)) == 1
forward = one("SynchedEntityData", two, forward_name)
store_name = invoke(forward, "", three).group(1)
store = one("SynchedEntityData", three, store_name)
write = invoke(store, item_owner, "(Ljava/lang/Object;)V")
notify = invoke(store, "net/minecraft/world/entity/Entity", "(" + accessor + ")V")
assert write.start() < notify.start()
item_name = write.group(1)
item = one("SynchedEntityData$DataItem", "(Ljava/lang/Object;)V", item_name)
assert len(re.findall(r"putfield[^\n]*Ljava/lang/Object;", item)) == 1
assert not re.search(r"\binvoke(?:virtual|static|special|interface|dynamic)\b", item)
if not srg:
    assert (forward_name, store_name, item_name, notify.group(1)) == ("set", "set", "setValue", "onSyncedDataUpdated")
result = dict(health=health_name, health_field=health_field, forward=forward_name,
              store=store_name, item=item_name, notify=notify.group(1))
(root / "efpi-health-contract.json").write_text(json.dumps(result))
print("FIX.7b actual HEALTH storage boundary verified:", "SRG" if srg else "official mapped", result)
