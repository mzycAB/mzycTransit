"""把红灯数码管收回 15 秒档：删掉 red_16..red_21 的模型与显示部件。

模组内所有红灯都只读 15..01（绿灯 10..01、人行灯 15..01），所以不保留 16 以上的数字。
"""
from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MODELS = ROOT / "src" / "main" / "resources" / "assets" / "mzyctransit" / "models" / "block"
DISPLAY_BS = ROOT / "src" / "main" / "resources" / "assets" / "mzyctransit" / "blockstates" / "traffic_light_display.json"

REMOVED = {f"red_{i:02d}" for i in range(16, 22)}


def main() -> None:
    for i in range(16, 22):
        path = MODELS / f"traffic_light_c3_digit_red_{i}.json"
        if path.exists():
            path.unlink()
            print("删除", path.name)

    data = json.loads(DISPLAY_BS.read_text(encoding="utf-8"))
    before = len(data["multipart"])
    data["multipart"] = [part for part in data["multipart"]
                         if part.get("when", {}).get("display") not in REMOVED]
    print(f"显示部件 {before} → {len(data['multipart'])}")
    DISPLAY_BS.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
