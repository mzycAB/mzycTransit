"""生成相位 6（按钮触发相位）的方块资源：blockstate / item model / 语言行。

相位 6 的方块外壳与相位 1..5 完全一致（同一套模型、同一套碰撞箱），
所以这里直接把对应相位 1 的文件复制一份改名，只有注册名不同。
另外补上红绿灯刷子的物品模型与语言。
"""
from __future__ import annotations

import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "mzyctransit"
BLOCKSTATES = ASSETS / "blockstates"
ITEM_MODELS = ASSETS / "models" / "item"
LANG = ASSETS / "lang" / "zh_cn.json"
EN_LANG = ASSETS / "lang" / "en_us.json"

AXES = ["ns", "ew"]
FUNCTIONS = ["straight", "left", "right", "uturn"]

DIRECTION_NAMES = {"ns": "南北", "ew": "东西"}
FUNCTION_NAMES = {
    "straight": "直行",
    "left": "左转",
    "right": "右转",
    "uturn": "掉头",
}
FAMILY_NAMES = {"traffic_light": "竖向红绿灯", "traffic_light_c5": "黄色红绿灯", "traffic_light_h10": "横向红绿灯"}

EN_FUNCTION_NAMES = {
    "straight": "Straight",
    "left": "Left Turn",
    "right": "Right Turn",
    "uturn": "U-Turn",
}
EN_FAMILY_NAMES = {
    "traffic_light": "Vertical Traffic Light",
    "traffic_light_c5": "Yellow Traffic Light",
    "traffic_light_h10": "Horizontal Traffic Light",
}


def phase6_ids(family: str) -> list[str]:
    ids: list[str] = []
    for axis in AXES:
        for function in FUNCTIONS:
            ids.append(f"{family}_p6_{function}_{axis}")
        ids.append(f"{family}_p6_straight_{axis}_arrow")
        ids.append(f"{family}_p6_straight_{axis}_tram")
    return ids


def phase1_source(name: str) -> str:
    return name.replace("_p6_", "_p1_")


def lang_for(block_id: str) -> str | None:
    """按注册名反推中文名；认不出来返回 None。"""
    for family, family_name in FAMILY_NAMES.items():
        prefix = family + "_p6_"
        if not block_id.startswith(prefix):
            continue
        rest = block_id[len(prefix):]
        style = ""
        if rest.endswith("_arrow"):
            rest = rest[: -len("_arrow")]
            style = "箭头直行"
        elif rest.endswith("_tram"):
            rest = rest[: -len("_tram")]
            style = "电车直行"
        # 末尾是 _ns / _ew，中文名里不体现
        core = rest[:-3]
        function_name = style or FUNCTION_NAMES.get(core)
        if function_name is None:
            return None
        # 相位 6 由按钮触发，方向不决定行为，名字里统一写“手动”
        return f"{family_name}-相位6-{function_name}-手动"
    return None


def main() -> None:
    created = 0
    for family in ("traffic_light", "traffic_light_c5", "traffic_light_h10"):
        for block_id in phase6_ids(family):
            source = phase1_source(block_id)
            for folder in (BLOCKSTATES, ITEM_MODELS):
                src = folder / f"{source}.json"
                dst = folder / f"{block_id}.json"
                if not src.exists():
                    raise SystemExit(f"缺少模板：{src}")
                if not dst.exists():
                    shutil.copyfile(src, dst)
                    created += 1

    # 人行红绿灯：只有方向
    for axis in AXES:
        block_id = f"traffic_light_r2_p6_{axis}"
        source = block_id.replace("_p6_", "_p1_")
        for folder in (BLOCKSTATES, ITEM_MODELS):
            src = folder / f"{source}.json"
            dst = folder / f"{block_id}.json"
            if not dst.exists():
                shutil.copyfile(src, dst)
                created += 1

    # 红绿灯刷子：用原版刷子的贴图，握在手里和 MTR 刷子一样
    brush_model = ITEM_MODELS / "traffic_light_brush.json"
    if not brush_model.exists():
        brush_model.write_text(json.dumps({
            "parent": "minecraft:item/handheld",
            "textures": {"layer0": "minecraft:item/brush"},
        }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        created += 1

    # 语言：先删掉旧的相位 6 与刷子条目，再整段补回，保证不重复
    data = json.loads(LANG.read_text(encoding="utf-8"))
    for key in [key for key in data if "_p6_" in key or "traffic_light_brush" in key]:
        del data[key]

    for family in ("traffic_light", "traffic_light_c5", "traffic_light_h10"):
        for block_id in phase6_ids(family):
            name = lang_for(block_id)
            if name is not None:
                data[f"block.mzyctransit.{block_id}"] = name
    for axis in AXES:
        data[f"block.mzyctransit.traffic_light_r2_p6_{axis}"] = "人行红绿灯-相位6-直行-手动"
    data["item.mzyctransit.traffic_light_brush"] = "红绿灯刷子"

    LANG.write_text(json.dumps(data, ensure_ascii=False, indent="\t") + "\n", encoding="utf-8")

    # 英文名同步一份，免得英文客户端显示成注册名
    en = json.loads(EN_LANG.read_text(encoding="utf-8"))
    for key in [key for key in en if "_p6_" in key or "traffic_light_brush" in key]:
        del en[key]
    for family in ("traffic_light", "traffic_light_c5", "traffic_light_h10"):
        for block_id in phase6_ids(family):
            prefix = family + "_p6_"
            rest = block_id[len(prefix):]
            style = ""
            if rest.endswith("_arrow"):
                rest = rest[: -len("_arrow")]
                style = "Straight Arrow"
            elif rest.endswith("_tram"):
                rest = rest[: -len("_tram")]
                style = "Tram Straight"
            function_name = style or EN_FUNCTION_NAMES.get(rest[:-3])
            if function_name is None:
                continue
            en[f"block.mzyctransit.{block_id}"] = (
                f"{EN_FAMILY_NAMES[family]} - Plan 6 - {function_name} - Manual")
    for axis in AXES:
        en[f"block.mzyctransit.traffic_light_r2_p6_{axis}"] = (
            "Pedestrian Traffic Light - Plan 6 - Straight - Manual")
    en["item.mzyctransit.traffic_light_brush"] = "Traffic Light Brush"
    EN_LANG.write_text(json.dumps(en, ensure_ascii=False, indent="\t") + "\n", encoding="utf-8")

    print(f"新增资源文件 {created} 个；语言条目已更新")


if __name__ == "__main__":
    main()
