import io, re
PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"
text = io.open(PATH, "r", encoding="utf-8").read()
text = re.sub(r"\t/\*\* 精简界面的直行图标[\s\S]*?\};\n\n", "", text, count=1)
old = "\t\tCOMPACT_SPRITES[TrafficLightPlan.Function.STRAIGHT.ordinal()] = BIG_STRAIGHT;"
new = "\t\t// 直行就是左转箭头顺时针转 90°，笔画粗细天然一致\n\t\tCOMPACT_SPRITES[TrafficLightPlan.Function.STRAIGHT.ordinal()] = rotateCW(BIG_LEFT);"
assert old in text
text = text.replace(old, new)
io.open(PATH, "w", encoding="utf-8").write(text)
print("BIG_STRAIGHT remaining:", text.count("BIG_STRAIGHT"))
