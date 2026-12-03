import io

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\client\java\com\mzycab\mzyctransit\client\UniversalLightScreen.java"

text = io.open(PATH, "r", encoding="utf-8").read()

OLD_LAYOUT = """\t\tint styleWidth = Math.max(56, this.font.width(straightStyle.label) + 16);
\t\tint modeWidth = Math.max(56, this.font.width(viewMode.label) + 16);
\t\tint offsetWidth = Math.max(72, this.font.width(offsetLabel()) + 16);
\t\tint styleX = this.width - 4 - styleWidth;
\t\tint modeX = styleX - 4 - modeWidth;
\t\tint offsetX = modeX - 4 - offsetWidth;
"""

NEW_LAYOUT = """\t\t// 每个按钮的宽度按它所有可能的文本取最宽的那一个，切换时不改宽度，位置就不会挪
\t\tint styleWidth = Math.max(56, widest("圆圈直行", "箭头直行") + 16);
\t\tint modeWidth = Math.max(56, widest("始终朝北", "跟随朝向", "精简界面") + 16);
\t\tint offsetWidth = Math.max(72, widest("朝向偏移：北", "朝向偏移：东", "朝向偏移：南", "朝向偏移：西") + 16);
\t\tint styleX = this.width - 4 - styleWidth;
\t\tint modeX = styleX - 4 - modeWidth;
\t\t// 朝向偏移排在“箭头直行”下面，右边缘对齐
\t\tint offsetX = styleX + styleWidth - offsetWidth;
"""

assert OLD_LAYOUT in text
text = text.replace(OLD_LAYOUT, NEW_LAYOUT)

OLD_OFFSET_BTN = """\t\t}).bounds(offsetX, BUTTON_ROW_Y, offsetWidth, BUTTON_HEIGHT).build());"""
NEW_OFFSET_BTN = """\t\t}).bounds(offsetX, BUTTON_ROW2_Y, offsetWidth, BUTTON_HEIGHT).build());"""
assert OLD_OFFSET_BTN in text
text = text.replace(OLD_OFFSET_BTN, NEW_OFFSET_BTN)

OLD_TOP = """\t\tthis.gridLeft = (this.width - gridWidth) / 2;
\t\tthis.gridTop = Math.max(HEADER, (this.height - gridHeight - HEADER) / 2 + HEADER);"""
NEW_TOP = """\t\tthis.gridLeft = (this.width - gridWidth) / 2;
\t\t// 顶到按钮区下面，不再垂直居中，省出一段上边距
\t\tthis.gridTop = HEADER;"""
assert OLD_TOP in text
text = text.replace(OLD_TOP, NEW_TOP)

# 常量：新增第二行按钮的 y，HEADER 跟着往下挪一点
OLD_CONST = """\tprivate static final int HEADER = 34;"""
NEW_CONST = """\tprivate static final int HEADER = 58;"""
assert OLD_CONST in text
text = text.replace(OLD_CONST, NEW_CONST)

OLD_ROW = """\tprivate static final int BUTTON_ROW_Y = 14;"""
NEW_ROW = """\tprivate static final int BUTTON_ROW_Y = 14;
\t/** 第二行按钮（朝向偏移），排在“箭头直行”下面。 */
\tprivate static final int BUTTON_ROW2_Y = 36;"""
assert OLD_ROW in text
text = text.replace(OLD_ROW, NEW_ROW)

# 取最宽文本的小工具，插在 offsetLabel 前
OLD_HELPER = """\t/** 指示按钮上的文字：朝向偏移按方位读。 */"""
NEW_HELPER = """\tprivate int widest(String... labels) {
\t\tint max = 0;
\t\tfor (String label : labels) {
\t\t\tmax = Math.max(max, this.font.width(label));
\t\t}
\t\treturn max;
\t}

\t/** 指示按钮上的文字：朝向偏移按方位读。 */"""
assert OLD_HELPER in text
text = text.replace(OLD_HELPER, NEW_HELPER)

io.open(PATH, "w", encoding="utf-8").write(text)
print("layout patched")
