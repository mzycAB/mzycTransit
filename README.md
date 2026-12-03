# mzycTransit

Minecraft 1.20.4 / Fabric 的城市交通装饰模组，作者 **crazyjinzai、mzycAB**，版本 **1.22.1204**，MIT 许可。游戏内 1 格 = 1 米实尺。

| 项目 | 值 |
| --- | --- |
| 模组 ID | `mzyctransit`（Fabric 强制小写） |
| 显示名 | `mzycTransit` |
| 创造模式标签 | `mzycTransit`（独立标签，图标为模组 logo，内含下面全部 14 个方块） |
| 依赖 | Minecraft 1.20.4、Fabric Loader ≥ 0.19.2、Fabric API |

## 方块

模型与贴图来自素材包 `../授权模型20261201`（第一批：杆件 4 + 灯头 3）与 `../授权模型20261202`（第二批：杆件 5），全部为四向朝向方块（放置时背对玩家）。

| 方块 ID | 名称 | 源 bbmodel | 碰撞箱 box 数 |
| --- | --- | --- | --- |
| `mzyctransit:bd_pole_1` | 粗灰色圆杆 | `bd_pole_1.bbmodel` | 7 |
| `mzyctransit:bd_pole_2` | 细灰色杆 | `bd_pole_2.bbmodel` | 1 |
| `mzyctransit:bd_pole_3` | 细灰色弯杆 | `bd_pole_3.bbmodel` | 26 |
| `mzyctransit:bd_pole_5` | 细灰色横杆 | `bd_pole_5.bbmodel` | 1 |
| `mzyctransit:bd_pole_7` | 细灰色横臂（支架） | `bd_pole_7.bbmodel` | 13 |
| `mzyctransit:bd_pole_9` | 粗灰色横臂（支架） | `bd_pole_9.bbmodel` | 9 |
| `mzyctransit:bd_pole_20` | 粗灰色圆杆（底座） | `bd_pole_20.bbmodel` | 12 |
| `mzyctransit:bd_pole_21` | 粗灰色圆杆（半砖） | `bd_pole_21.bbmodel` | 12 |
| `mzyctransit:white_pole_4c` | 灰色横杆 | `white_pole_4c.bbmodel` | 1 |
| `mzyctransit:traffic_light_c3` | 圆框红绿灯-南北 | `jinzai_traffic_light_c3.bbmodel` | 140 |
| `mzyctransit:traffic_light_c3_ew` | 圆框红绿灯-东西 | 复用 c3 模型 | 140 |
| `mzyctransit:traffic_light_c3_all` | 圆框红绿灯-全能 | 复用 c3 熄灭态模型 | 140 |
| `mzyctransit:traffic_light_h10` | 圆框横型红绿灯 | `jinzai_traffic_light_h10.bbmodel` | 139 |
| `mzyctransit:traffic_light_r2` | 新版无框人行道红绿灯 | `jinzai_traffic_light_r2.bbmodel` | 84 |

## 碰撞箱

- 由**建模本身**生成：脚本按每个 cube 元素（含 element rotation 的 8 角包围盒）算出一个 box，去重后作为该方块 north 朝向的碰撞箱，再随 `facing` 做 90° / 180° / 270° 旋转（`DirectionalModelBlock#rotate`，与 blockstate 的 `y` 完全一致）。
- **碰撞箱与建模严格一致，不再裁剪到 `0..16`**：模型伸到方块格外的那部分照样有碰撞和选中轮廓——红绿灯上下出格最多 4.5 / 5 px、前沿灯框出格 8.4 px，弯杆顶端上探 9 px，`bd_pole_7` / `bd_pole_9` 的支架向左出格 11 px，`bd_pole_21` 的半砖底座在下方 8 px。
- 因此贴着这些方块走会真的被凸出部分挡住，不会“看得见碰不到”，也不会出现“只有一格轮廓内有碰撞”。代价是跨越格子边界的碰撞：`bd_pole_21` 的半砖底座会落到下面那一格、`bd_pole_7` / `bd_pole_9` 的支架会伸进左侧相邻一格，这些都是模型本来的形状。
- 数据全部在 `ModelShapes.java`（生成文件，勿手改），格式是像素坐标 `{x0, y0, z0, x1, y1, z1}`；重新生成用 `tools/rebuild_shapes.ps1`（直接读 `assets/mzyctransit/models/block/*.json`，所以形状与画面必定一致）。

## 圆框红绿灯：开关机与灯色循环

圆框红绿灯现在有三个变体：

- **圆框红绿灯-南北**（traffic_light_c3）：放置时默认开机进入循环；石斧右键开机/关机。开机后自动运行灯色循环：绿灯 26 秒（前 16 秒只亮绿灯，最后 10 秒数码管绿色数字倒数 10→01，每秒一跳）→ 黄灯 3 秒 → 红灯 31 秒（前 16 秒只亮红灯，最后 15 秒红色数字倒数 15→01），周而复始（循环以绿灯开头）。循环按世界时钟对齐，全服所有开机的灯同步切换，亮度跟着灯色变化（点亮 15 级、关机 0 级）。
- **圆框红绿灯-东西**（traffic_light_c3_ew）：南北版的副本，相位表不同——红色开头：红 31 秒（倒数 15→01）→ 绿 26 秒（倒数 10→01）→ 黄 3 秒。与南北版（绿 26 → 黄 3 → 红 31）同开时正好两向互补放行。
- **圆框红绿灯-全能**（traffic_light_c3_all）：常灭静态版，没有动态循环，也不响应石斧。

开机状态点亮的灯位换成发光圆形灯镜贴图。关机后再次开机，会从全局时钟的当前相位继续同步循环。

倒计时数字不复制灯体：灯镜模型（熄灭 / 绿 / 黄 / 红）与只含数码段的模型（`traffic_light_c3_digit_green_10..01`、`..._digit_red_15..01`）在 blockstate 里用 `multipart` 拼接，外观与旧版完全一致。资源体积从逐个复制灯体的 4.5 MB 降到约 0.65 MB，烘焙元素从约 1.7 万降到约 1.3 千。生成脚本 `tools/generate_c3_countdown.ps1`（88 模板取自 `../授权模型20261201/traffic_light_c3_88.json`）。

## 破坏粒子

原版的破坏碎屑是**按碰撞箱里每个 box 撒**的（每个 box 至少 2×2×2 个），灯头这种七八十个 box 的模型一破就是几百个彩色粒子。所以：

- 三个灯头方块用 `Properties#noTerrainParticles()` 关掉原版地形粒子（连带挖掘碎屑一起关掉，否则挖的时候同样会爆）；
- 碎屑改由 `DirectionalModelBlock#onRemove` 在方块被移除为空气时按模型包围盒撒 16 个自定义粒子 `mzyctransit:block_break`，贴图取自模型，颜色还是红绿灯自己的红/黄/绿/灰；
- 必须用**自定义粒子类型**而不是原版 `minecraft:block`：客户端的 `TerrainParticle$Provider` 会按方块状态上的 `noTerrainParticles` 标记拒收粒子，灯头恰恰关了这个标记——所以服务端发原版粒子等于白发。客户端工厂（`MzycTransitClient`）注册在 `mzyctransit:block_break` 上，直接 `new TerrainParticle`，绕开这道闸门；
- 挂 `onRemove` 而不是 `playerWillDestroy` 是有意的：后者只在生存模式破坏流程里被调，创造模式 / 爆炸 / 指令清空走 `Level#destroyBlock`，不会经过它；
- 四个杆件 box 少，保持原版行为不变。


## 模型转换

`tools/import_bbmodels.ps1` 负责从 `../授权模型20261201/*.bbmodel` 一键生成全部资源与形状数据：

1. 抽出内嵌贴图 → `assets/mzyctransit/textures/block/<name>.png`；
2. `elements` 原样转换，UV 由贴图像素坐标换算为 Minecraft 的 0..16；元素旋转转成 `{"origin","axis","angle","rescale"}`；
3. 1.20.4 的面不支持 UV `rotation`，BB 的面旋转已丢弃——受影响的面只在 c3 里，且都是贴图纯色区块，视觉无差异；
4. 生成 blockstate（`facing` 四向）、物品模型，以及 `ModelShapes` + 每个方块一个的 Java 类。

自检脚本：`tools/validate_models.ps1`（检查 JSON 可解析、from/to、uv 范围、rotation 合法性、模型/贴图引用是否齐全）。

## 模型来源与致谢

杆件与红绿灯模型、贴图**改编自 JINZAI Traffic Lights（津仔的交通灯）**，美术素材版权 **Crzay津仔**，代码与配置版权 **QiZhang**，MIT 许可。完整声明与许可全文见 `src/main/resources/THIRD_PARTY_NOTICES.txt`（会打进 jar 根目录）。

## 构建

```powershell
$env:JAVA_HOME = "C:\Users\user\Desktop\5\jdk25\jdk-25.0.5.1+2"
cd C:\Users\user\Desktop\5\mzycTransit-1.20.4
.\gradlew.bat clean build --no-daemon
```

产物：`build/libs/mzycTransit-1.22.1204.jar`（不含 `sources` 变体，装进 `mods` 的只有这一个）。

## 许可

本模组以 MIT 许可发布，许可全文见 `LICENSE`。









