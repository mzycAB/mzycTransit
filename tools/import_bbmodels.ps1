# ============================================================
#  从 授权模型20261201\*.bbmodel 导入方块模型
#  - 抽出内嵌贴图 -> assets/mzyctransit/textures/block/<id>.png
#  - 生成 models/block/<id>.json、models/item/<id>.json、blockstates/<id>.json
#  - 按 cube 元素（含 element rotation 的 8 角包围盒）生成碰撞箱数据 ModelShapes.java
#  - 生成每方块一个的 Java 方块类
#  说明：1.20.4 的方块模型 face 不支持 "rotation"（BB 的 face UV 旋转），
#        已确认这些面在贴图上都是纯色区块，忽略旋转不会有视觉差异。
# ============================================================
#Requires -Version 7
$ErrorActionPreference = 'Stop'

$src          = 'C:\Users\user\Desktop\5\授权模型20261201'
$root         = 'C:\Users\user\Desktop\5\mzycTransit-1.20.4'
$assetRoot    = Join-Path $root 'src\main\resources\assets\mzyctransit'
$javaBlockDir = Join-Path $root 'src\main\java\com\mzycab\mzyctransit\block'
$texDir       = Join-Path $assetRoot 'textures\block'
$modelDir     = Join-Path $assetRoot 'models\block'
$itemDir      = Join-Path $assetRoot 'models\item'
$stateDir     = Join-Path $assetRoot 'blockstates'
foreach ($d in @($texDir, $modelDir, $itemDir, $stateDir, $javaBlockDir)) {
	New-Item -ItemType Directory -Force -Path $d | Out-Null
}

$inv = [System.Globalization.CultureInfo]::InvariantCulture

function Fmt([double]$v, [int]$dec = 4) {
	$r = [math]::Round($v, $dec)
	if ([math]::Abs($r - [math]::Round($r)) -lt 0.0000001) { return ([long][math]::Round($r)).ToString($inv) }
	return $r.ToString(('0.' + ('#' * $dec)), $inv)
}
function FmtArr($vals) { return '[' + (($vals | ForEach-Object { Fmt ([double]$_) }) -join ', ') + ']' }

# 元素旋转后的 8 角包围盒（像素坐标）。返回值：0..5 = 裁剪到 0..16 后的 box，
# 6..11 = 未裁剪的 minx,maxx,miny,maxy,minz,maxz
function ElementBox($el) {
	$rx = 0.0; $ry = 0.0; $rz = 0.0
	if ($el.rotation) {
		if ($el.rotation[0]) { $rx = [double]$el.rotation[0] }
		if ($el.rotation[1]) { $ry = [double]$el.rotation[1] }
		if ($el.rotation[2]) { $rz = [double]$el.rotation[2] }
	}
	$ox = [double]$el.origin[0]; $oy = [double]$el.origin[1]; $oz = [double]$el.origin[2]
	$x0 = [double]$el.from[0]; $y0 = [double]$el.from[1]; $z0 = [double]$el.from[2]
	$x1 = [double]$el.to[0];   $y1 = [double]$el.to[1];   $z1 = [double]$el.to[2]

	$xs = [double[]]@(); $ys = [double[]]@(); $zs = [double[]]@()
	foreach ($x in @($x0, $x1)) {
		foreach ($y in @($y0, $y1)) {
			foreach ($z in @($z0, $z1)) {
				$px = $x; $py = $y; $pz = $z
				if ($rx -ne 0) {
					$a = [math]::PI * $rx / 180
					$dy = $py - $oy; $dz = $pz - $oz
					$py = $oy + $dy * [math]::Cos($a) - $dz * [math]::Sin($a)
					$pz = $oz + $dy * [math]::Sin($a) + $dz * [math]::Cos($a)
				}
				if ($ry -ne 0) {
					$a = [math]::PI * $ry / 180
					$dz = $pz - $oz; $dx = $px - $ox
					$pz = $oz + $dz * [math]::Cos($a) - $dx * [math]::Sin($a)
					$px = $ox + $dz * [math]::Sin($a) + $dx * [math]::Cos($a)
				}
				if ($rz -ne 0) {
					$a = [math]::PI * $rz / 180
					$dx = $px - $ox; $dy = $py - $oy
					$px = $ox + $dx * [math]::Cos($a) - $dy * [math]::Sin($a)
					$py = $oy + $dx * [math]::Sin($a) + $dy * [math]::Cos($a)
				}
				$xs += $px; $ys += $py; $zs += $pz
			}
		}
	}
	$mnx = ($xs | Measure-Object -Minimum).Minimum; $mxx = ($xs | Measure-Object -Maximum).Maximum
	$mny = ($ys | Measure-Object -Minimum).Minimum; $mxy = ($ys | Measure-Object -Maximum).Maximum
	$mnz = ($zs | Measure-Object -Minimum).Minimum; $mxz = ($zs | Measure-Object -Maximum).Maximum

	# 碰撞箱：与建模严格一致，不裁剪到 0..16（伸出方块格的部分同样参与碰撞）
	$bx0 = $mnx; $by0 = $mny; $bz0 = $mnz
	$bx1 = $mxx; $by1 = $mxy; $bz1 = $mxz
	return @($bx0, $by0, $bz0, $bx1, $by1, $bz1, $mnx, $mxx, $mny, $mxy, $mnz, $mxz)
}

$models = @(
	[ordered]@{ id = 'bd_pole_1'; file = 'bd_pole_1.bbmodel';                cls = 'BdPole1Block';       field = 'BD_POLE_1';       zh = '粗灰色圆杆' }
	[ordered]@{ id = 'bd_pole_2'; file = 'bd_pole_2.bbmodel';                cls = 'BdPole2Block';       field = 'BD_POLE_2';       zh = '细灰色杆' }
	[ordered]@{ id = 'bd_pole_3'; file = 'bd_pole_3.bbmodel';                cls = 'BdPole3Block';       field = 'BD_POLE_3';       zh = '细灰色弯杆' }
	[ordered]@{ id = 'bd_pole_5'; file = 'bd_pole_5.bbmodel';                cls = 'BdPole5Block';       field = 'BD_POLE_5';       zh = '细灰色横杆' }
	[ordered]@{ id = 'traffic_light_c3';  file = 'jinzai_traffic_light_c3.bbmodel';  cls = 'TrafficLightC3Block';  field = 'TRAFFIC_LIGHT_C3';  zh = '圆框红绿灯' }
	[ordered]@{ id = 'traffic_light_h10'; file = 'jinzai_traffic_light_h10.bbmodel'; cls = 'TrafficLightH10Block'; field = 'TRAFFIC_LIGHT_H10'; zh = '圆框横型红绿灯' }
	[ordered]@{ id = 'traffic_light_r2';  file = 'jinzai_traffic_light_r2.bbmodel';  cls = 'TrafficLightR2Block';  field = 'TRAFFIC_LIGHT_R2';  zh = '新版无框人行道红绿灯' }
)

$shapeEntries = @()   # 每个模型的 double[][] Java 源码
$report = @()

foreach ($m in $models) {
	$bb = Get-Content -LiteralPath (Join-Path $src $m.file) -Raw | ConvertFrom-Json
	$tw = [double]$bb.textures[0].width
	$th = [double]$bb.textures[0].height

	# ---- 1) 贴图 ----
	$dataUri = $bb.textures[0].source
	if (-not $dataUri) { $dataUri = $bb.textures[0].relative_path }
	$b64 = $dataUri.Substring($dataUri.IndexOf(',') + 1)
	[System.IO.File]::WriteAllBytes((Join-Path $texDir ($m.id + '.png')), [System.Convert]::FromBase64String($b64))

	# ---- 2) 方块模型 JSON ----
	$sb = New-Object System.Text.StringBuilder
	[void]$sb.AppendLine('{')
	[void]$sb.AppendLine('	"parent": "minecraft:block/block",')
	[void]$sb.AppendLine('	"textures": {')
	[void]$sb.AppendLine(('		"0": "mzyctransit:block/' + $m.id + '",'))
	[void]$sb.AppendLine(('		"particle": "mzyctransit:block/' + $m.id + '"'))
	[void]$sb.AppendLine('	},')
	if ($bb.display) {
		$disp = $bb.display | ConvertTo-Json -Depth 8 -Compress
		[void]$sb.AppendLine('	"display": ' + $disp + ',')
	}
	[void]$sb.AppendLine('	"elements": [')

	$faceCount = 0
	$elCount = 0
	$boxKeys = New-Object System.Collections.Generic.HashSet[string]
	$boxes = New-Object System.Collections.Generic.List[double[]]
	$dropped = 0
	$rawY = @(); $rawZ = @(); $rawX = @()

	$exported = @($bb.elements | Where-Object { $_.export -ne $false })
	for ($i = 0; $i -lt $exported.Count; $i++) {
		$el = $exported[$i]

		# 碰撞箱
		$b = ElementBox $el
		$rawX += $b[6]; $rawX += $b[7]; $rawY += $b[8]; $rawY += $b[9]; $rawZ += $b[10]; $rawZ += $b[11]
		if (($b[3] - $b[0]) -gt 0.0009 -and ($b[4] - $b[1]) -gt 0.0009 -and ($b[5] - $b[2]) -gt 0.0009) {
			$key = ((Fmt $b[0]), (Fmt $b[1]), (Fmt $b[2]), (Fmt $b[3]), (Fmt $b[4]), (Fmt $b[5])) -join ' '
			if ($boxKeys.Add($key)) {
				$boxes.Add([double[]]@(
					[double]::Parse((Fmt $b[0]), $inv), [double]::Parse((Fmt $b[1]), $inv), [double]::Parse((Fmt $b[2]), $inv),
					[double]::Parse((Fmt $b[3]), $inv), [double]::Parse((Fmt $b[4]), $inv), [double]::Parse((Fmt $b[5]), $inv)))
			}
		} else {
			$dropped++
		}

		# 面
		$faceLines = New-Object System.Collections.Generic.List[string]
		foreach ($dir in @('north', 'east', 'south', 'west', 'up', 'down')) {
			$f = $el.faces.$dir
			if (-not $f) { continue }
			if ($null -eq $f.texture) { continue }
			$u1 = [double]$f.uv[0] * 16.0 / $tw
			$v1 = [double]$f.uv[1] * 16.0 / $th
			$u2 = [double]$f.uv[2] * 16.0 / $tw
			$v2 = [double]$f.uv[3] * 16.0 / $th
			$faceLines.Add('				"' + $dir + '": {"uv": ' + (FmtArr @($u1, $v1, $u2, $v2)) + ', "texture": "#0"}')
		}
		if ($faceLines.Count -eq 0) { continue }
		$faceCount += $faceLines.Count
		$elCount++

		if ($elCount -gt 1) { [void]$sb.AppendLine(',') }
		[void]$sb.AppendLine('		{')
		[void]$sb.AppendLine('			"from": ' + (FmtArr $el.from) + ',')
		[void]$sb.AppendLine('			"to": ' + (FmtArr $el.to) + ',')
		$rx = 0.0; $ry = 0.0; $rz = 0.0
		if ($el.rotation) {
			$rx = [double]$el.rotation[0]; $ry = [double]$el.rotation[1]; $rz = [double]$el.rotation[2]
		}
		if (($rx -ne 0) -or ($ry -ne 0) -or ($rz -ne 0)) {
			$axis = 'y'; $angle = $ry
			if ($rx -ne 0) { $axis = 'x'; $angle = $rx }
			if ($rz -ne 0) { $axis = 'z'; $angle = $rz }
			[void]$sb.AppendLine('			"rotation": {"origin": ' + (FmtArr $el.origin) + ', "axis": "' + $axis + '", "angle": ' + (Fmt $angle) + ', "rescale": false},')
		}
		[void]$sb.AppendLine('			"faces": {')
		[void]$sb.AppendLine(($faceLines -join (',' + [Environment]::NewLine)))
		[void]$sb.AppendLine('			}')
		[void]$sb.Append('		}')
	}
	if ($elCount -gt 0) { [void]$sb.AppendLine('') }
	[void]$sb.AppendLine('	]')
	[void]$sb.AppendLine('}')
	$modelPath = Join-Path $modelDir ($m.id + '.json')
	[System.IO.File]::WriteAllText($modelPath, $sb.ToString(), (New-Object System.Text.UTF8Encoding($false)))

	# ---- 3) 物品模型 ----
	$itemJson = '{' + [Environment]::NewLine + '	"parent": "mzyctransit:block/' + $m.id + '"' + [Environment]::NewLine + '}' + [Environment]::NewLine
	[System.IO.File]::WriteAllText((Join-Path $itemDir ($m.id + '.json')), $itemJson, (New-Object System.Text.UTF8Encoding($false)))

	# ---- 4) blockstate ----
	$bsb = New-Object System.Text.StringBuilder
	[void]$bsb.AppendLine('{')
	[void]$bsb.AppendLine('	"variants": {')
	[void]$bsb.AppendLine(('		"facing=north": {"model": "mzyctransit:block/' + $m.id + '"},'))
	[void]$bsb.AppendLine(('		"facing=east": {"model": "mzyctransit:block/' + $m.id + '", "y": 90},'))
	[void]$bsb.AppendLine(('		"facing=south": {"model": "mzyctransit:block/' + $m.id + '", "y": 180},'))
	[void]$bsb.AppendLine(('		"facing=west": {"model": "mzyctransit:block/' + $m.id + '", "y": 270}'))
	[void]$bsb.AppendLine('	}')
	[void]$bsb.AppendLine('}')
	[System.IO.File]::WriteAllText((Join-Path $stateDir ($m.id + '.json')), $bsb.ToString(), (New-Object System.Text.UTF8Encoding($false)))

	# ---- 5) 碰撞箱 Java 数据 ----
	$arr = New-Object System.Text.StringBuilder
	for ($i = 0; $i -lt $boxes.Count; $i++) {
		$bx = $boxes[$i]
		[void]$arr.AppendLine('		{' + (Fmt $bx[0]) + ', ' + (Fmt $bx[1]) + ', ' + (Fmt $bx[2]) + ', ' + (Fmt $bx[3]) + ', ' + (Fmt $bx[4]) + ', ' + (Fmt $bx[5]) + '},')
	}
	$shapeEntries += ('	/** ' + $m.zh + '（' + $m.file + '） */' + [Environment]::NewLine +
		'	public static final double[][] ' + $m.field + ' = {' + [Environment]::NewLine +
		$arr.ToString() + '	};' + [Environment]::NewLine)

	$report += [pscustomobject]@{
		id       = $m.id
		elements = $elCount
		failed   = $exported.Count - $elCount
		faces    = $faceCount
		boxes    = $boxes.Count
		dropped  = $dropped
		rawX     = ('{0}..{1}' -f (Fmt ($rawX | Measure-Object -Minimum).Minimum), (Fmt ($rawX | Measure-Object -Maximum).Maximum))
		rawY     = ('{0}..{1}' -f (Fmt ($rawY | Measure-Object -Minimum).Minimum), (Fmt ($rawY | Measure-Object -Maximum).Maximum))
		rawZ     = ('{0}..{1}' -f (Fmt ($rawZ | Measure-Object -Minimum).Minimum), (Fmt ($rawZ | Measure-Object -Maximum).Maximum))
	}
}

# ---- 6) ModelShapes.java ----
$shapes = New-Object System.Text.StringBuilder
[void]$shapes.AppendLine('package com.mzycab.mzyctransit.block;')
[void]$shapes.AppendLine('')
[void]$shapes.AppendLine('/**')
[void]$shapes.AppendLine(' * 由 tools/import_bbmodels.ps1 依据 授权模型20261201 下的 bbmodel 自动生成，请勿手改。')
[void]$shapes.AppendLine(' * 每个 box 为 6 个像素坐标 {x0, y0, z0, x1, y1, z1}，取 cube 元素（含 element rotation）的 8 角包围盒，')
[void]$shapes.AppendLine(' * 与建模一致、不裁剪到 0..16；朝向旋转在 DirectionalModelBlock 中完成。')
[void]$shapes.AppendLine(' */')
[void]$shapes.AppendLine('public final class ModelShapes {')
[void]$shapes.AppendLine('	private ModelShapes() {')
[void]$shapes.AppendLine('	}')
[void]$shapes.AppendLine('')
[void]$shapes.AppendLine(($shapeEntries -join [Environment]::NewLine))
[void]$shapes.AppendLine('}')
[System.IO.File]::WriteAllText((Join-Path $javaBlockDir 'ModelShapes.java'), $shapes.ToString(), (New-Object System.Text.UTF8Encoding($false)))

# ---- 7) 每个方块一个 Java 类 ----
foreach ($m in $models) {
	$jb = New-Object System.Text.StringBuilder
	[void]$jb.AppendLine('package com.mzycab.mzyctransit.block;')
	[void]$jb.AppendLine('')
	[void]$jb.AppendLine('import com.mojang.serialization.MapCodec;')
	[void]$jb.AppendLine('import net.minecraft.world.level.block.HorizontalDirectionalBlock;')
	[void]$jb.AppendLine('import net.minecraft.world.level.block.state.BlockBehaviour;')
	[void]$jb.AppendLine('')
	[void]$jb.AppendLine('/** ' + $m.zh + '，模型与碰撞箱来自 ' + $m.file + '。 */')
	[void]$jb.AppendLine('public class ' + $m.cls + ' extends DirectionalModelBlock {')
	[void]$jb.AppendLine('	public static final MapCodec<' + $m.cls + '> CODEC = simpleCodec(' + $m.cls + '::new);')
	[void]$jb.AppendLine('')
	[void]$jb.AppendLine('	public ' + $m.cls + '(BlockBehaviour.Properties properties) {')
	[void]$jb.AppendLine('		super(properties, ModelShapes.' + $m.field + ');')
	[void]$jb.AppendLine('	}')
	[void]$jb.AppendLine('')
	[void]$jb.AppendLine('	@Override')
	[void]$jb.AppendLine('	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {')
	[void]$jb.AppendLine('		return CODEC;')
	[void]$jb.AppendLine('	}')
	[void]$jb.AppendLine('}')
	[System.IO.File]::WriteAllText((Join-Path $javaBlockDir ($m.cls + '.java')), $jb.ToString(), (New-Object System.Text.UTF8Encoding($false)))
}

$report | Format-Table -AutoSize | Out-String -Width 200 | Write-Output
