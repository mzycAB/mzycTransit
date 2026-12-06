"""检查原版资源里有没零厚度元素，以及 BlockElement 是否做厚度校验。"""
import json
import zipfile
import os

JAR = r"C:\Users\user\.gradle\caches\fabric-loom\minecraftMaven\net\minecraft\minecraft-merged\1.20.4-loom.mappings.1_20_4.layered+hash.2198-v2\minecraft-merged-1.20.4-loom.mappings.1_20_4.layered+hash.2198-v2.jar"

zero = []
checked = 0
with zipfile.ZipFile(JAR) as archive:
    names = [n for n in archive.namelist() if n.startswith("assets/minecraft/models/") and n.endswith(".json")]
    for name in names:
        try:
            data = json.loads(archive.read(name).decode("utf-8"))
        except Exception:
            continue
        for element in data.get("elements", []) or []:
            checked += 1
            f, t = element.get("from"), element.get("to")
            if not f or not t:
                continue
            if any(abs(a - b) < 1e-9 for a, b in zip(f, t)):
                zero.append((name, f, t, [e for e in (element.get("faces") or {})]))
print("vanilla models:", len(names), "elements:", checked, "zero-thickness elements:", len(zero))
for entry in zero[:10]:
    print("  ", entry[0], entry[1], "->", entry[2], "faces:", entry[3])
