import io

PATH = r"C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\java\com\mzycab\mzyctransit\MzycTransit.java"

with io.open(PATH, "r", encoding="utf-8") as handle:
    text = handle.read()

old = """\t\tFriendlyByteBuf reply = PacketByteBufs.create();
\t\treply.writeBoolean(ok);
\t\treply.writeVarInt(preset);
\t\treply.writeVarInt(functionId);
\t\treply.writeVarInt(axisId);
\t\treply.writeBoolean(arrowStraight);
\t\tServerPlayNetworking.send(player, LIGHT_RESULT_CHANNEL, reply);
\t\tif (!ok) {
\t\t\tplayer.displayClientMessage(UI_FAILED, true);
\t\t}"""

new = """\t\tComponent message = ok ? Component.literal("UI操作成功：" + target.getName().getString()) : UI_FAILED;
\t\tplayer.displayClientMessage(message, false);"""

if old not in text:
    print("MISS replaceLight block")
text = text.replace(old, new)

# 文档同步：不再走回包通道
text = text.replace(
    "通过则替换为点亮态，无论成败都回一条结果给客户端显示“UI操作成功/失败”。",
    "通过则替换为点亮态，无论成败都直接在聊天栏回一条“UI操作成功/失败”。")

with io.open(PATH, "w", encoding="utf-8") as handle:
    handle.write(text)
print("done")
