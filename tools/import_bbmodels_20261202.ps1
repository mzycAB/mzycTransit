# ============================================================
#  导入 授权模型20261202\*.bbmodel（第二批杆件）
#  - 抽出 bbmodel 内嵌贴图 -> assets/mzyctransit/textures/block/<id>.png
#  - 生成 models/block/<id>.json、models/item/<id>.json、blockstates/<id>.json（facing 四向）
#  - 按 cube 元素（含 element rotation 的 8 角包围盒）算碰撞箱，追加进 ModelShapes.java
#  - 生成每方块一个的 Java 方块类（继承 DirectionalModelBlock）
#  与第一批（授权模型20261201）的处理规则完全一致，追加而非重建，不影响已有方块。
# ============================================================
#Requires -Version 7
$ErrorActionPreference = 'Stop'

$src          = 'C:\Users\user\Desktop\5\授权模型20261202'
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
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Fmt([double]$v, [int]$dec = 4) {
	$r = [math]::Round($v, $dec)
	if ([math]::Abs($r - [math]::Round($r)) -lt 0.0000001) { return ([long][math]::Round($r)).ToString($inv) }
	return $r.ToString(('0.' + ('#' * $dec)), $inv)
}
function FmtArr($vals) { return '[' + (($vals | ForEach-Object { Fmt ([double]$_) }) -join ', ') + ']' }

# 元素旋转后的 8 角包围盒（像素坐标）。0..5 = 裁剪到 0..16 后的 box，6..11 = 未裁剪的 min/max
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

	# 碰撞箱：与建模严格一致，不裁剪到 0..16
	$bx0 = $mnx; $by0 = $mny; $bz0 = $mnz
	$bx1 = $mxx; $by1 = $mxy; $bz1 = $mxz
	return @($bx0, $by0, $bz0, $bx1, $by1, $bz1, $mnx, $mxx, $mny, $mxy, $mnz, $mxz)
}

$models = @(
	[ordered]@{ id = 'bd_pole_20';    cls = 'BdPole20Block';    field = 'BD_POLE_20';    zh = '粗灰色圆杆（带底座）' }
	[ordered]@{ id = 'bd_pole_21';    cls = 'BdPole21Block';    field = 'BD_POLE_21';    zh = '粗灰色圆杆（底座下沉）' }
	[ordered]@{ id = 'bd_pole_7';     cls = 'BdPole7Block';     field = 'BD_POLE_7';     zh = '细灰色横臂（带安装支架）' }
	[ordered]@{ id = 'bd_pole_9';     cls = 'BdPole9Block';     field = 'BD_POLE_9';     zh = '粗灰色横臂（带安装支架）' }
	[ordered]@{ id = 'white_pole_4c'; cls = 'WhitePole4cBlock'; field = 'WHITE_POLE_4C'; zh = '白色横杆' }
)

$shapeEntries = @()
$report = @()

foreach ($m in $models) {
	$bbPath = Join-Path $src ($m.id + '.bbmodel')
	if (-not (Test-Path -LiteralPath $bbPath)) { throw "缺少模型文件：$bbPath" }
	$bb = Get-Content -LiteralPath $bbPath -Raw | ConvertFrom-Json
	$tw = [double]$bb.textures[0].width
	$th = [double]$bb.textures[0].height

	# ---- 1) 贴图（bbmodel 内嵌 base64；若为外链则用同名 png） ----
	$outTex = Join-Path $texDir ($m.id + '.png')
	if ($bb.textures[0].source) {
		$b64 = $bb.textures[0].source.Substring($bb.textures[0].source.IndexOf(',') + 1)
		[System.IO.File]::WriteAllBytes($outTex, [System.Convert]::FromBase64String($b64))
	} else {
		Copy-Item -LiteralPath (Join-Path $src ($m.id + '.png')) -Destination $outTex -Force
	}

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

	$elCount = 0
	$boxKeys = New-Object System.Collections.Generic.HashSet[string]
	$boxes = New-Object System.Collections.Generic.List[double[]]
	$dropped = 0
	$rawX = @(); $rawY = @(); $rawZ = @()

	$exported = @($bb.elements | Where-Object { $_.export -ne $false })
	for ($i = 0; $i -lt $exported.Count; $i++) {
		$el = $exported[$i]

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

		$faceLines = New-Object System.Collections.Generic.List[string]
		foreach ($dir in @('north', 'east', 'south', 'west', 'up', 'down')) {
			$f = $el.faces.$dir
			if ($null -eq $f) { continue }
			if ($null -eq $f.texture) { continue }
			$u1 = [double]$f.uv[0] * 16.0 / $tw
			$v1 = [double]$f.uv[1] * 16.0 / $th
			$u2 = [double]$f.uv[2] * 16.0 / $tw
			$v2 = [double]$f.uv[3] * 16.0 / $th
			$faceLines.Add('				"' + $dir + '": {"uv": ' + (FmtArr @($u1, $v1, $u2, $v2)) + ', "texture": "#0"}')
		}
		if ($faceLines.Count -eq 0) { continue }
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
	[System.IO.File]::WriteAllText((Join-Path $modelDir ($m.id + '.json')), $sb.ToString(), $utf8NoBom)

	# ---- 3) 物品模型 ----
	$itemJson = '{' + [Environment]::NewLine + '	"parent": "mzyctransit:block/' + $m.id + '"' + [Environment]::NewLine + '}' + [Environment]::NewLine
	[System.IO.File]::WriteAllText((Join-Path $itemDir ($m.id + '.json')), $itemJson, $utf8NoBom)

	# ---- 4) blockstate（facing 四向） ----
	$bsb = New-Object System.Text.StringBuilder
	[void]$bsb.AppendLine('{')
	[void]$bsb.AppendLine('	"variants": {')
	[void]$bsb.AppendLine(('		"facing=north": {"model": "mzyctransit:block/' + $m.id + '"},'))
	[void]$bsb.AppendLine(('		"facing=east": {"model": "mzyctransit:block/' + $m.id + '", "y": 90},'))
	[void]$bsb.AppendLine(('		"facing=south": {"model": "mzyctransit:block/' + $m.id + '", "y": 180},'))
	[void]$bsb.AppendLine(('		"facing=west": {"model": "mzyctransit:block/' + $m.id + '", "y": 270}'))
	[void]$bsb.AppendLine('	}')
	[void]$bsb.AppendLine('}')
	[System.IO.File]::WriteAllText((Join-Path $stateDir ($m.id + '.json')), $bsb.ToString(), $utf8NoBom)

	# ---- 5) 碰撞箱 Java 数据（追加块） ----
	$arr = New-Object System.Text.StringBuilder
	for ($i = 0; $i -lt $boxes.Count; $i++) {
		$bx = $boxes[$i]
		[void]$arr.AppendLine('		{' + (Fmt $bx[0]) + ', ' + (Fmt $bx[1]) + ', ' + (Fmt $bx[2]) + ', ' + (Fmt $bx[3]) + ', ' + (Fmt $bx[4]) + ', ' + (Fmt $bx[5]) + '},')
	}
	$shapeEntries += ('	/** ' + $m.zh + '（' + $m.id + '.bbmodel） */' + [Environment]::NewLine +
		'	public static final double[][] ' + $m.field + ' = {' + [Environment]::NewLine +
		$arr.ToString() + '	};' + [Environment]::NewLine)

	$report += [pscustomobject]@{
		id       = $m.id
		elements = $elCount
		dropped  = $dropped
		boxes    = $boxes.Count
		rawX     = ('{0}..{1}' -f (Fmt ($rawX | Measure-Object -Minimum).Minimum), (Fmt ($rawX | Measure-Object -Maximum).Maximum))
		rawY     = ('{0}..{1}' -f (Fmt ($rawY | Measure-Object -Minimum).Minimum), (Fmt ($rawY | Measure-Object -Maximum).Maximum))
		rawZ     = ('{0}..{1}' -f (Fmt ($rawZ | Measure-Object -Minimum).Minimum), (Fmt ($rawZ | Measure-Object -Maximum).Maximum))
	}
}

# ---- 6) 追加到 ModelShapes.java（保留第一批内容，插在类结尾大括号之前） ----
$shapesPath = Join-Path $javaBlockDir 'ModelShapes.java'
$text = [System.IO.File]::ReadAllText($shapesPath)
$idx = $text.LastIndexOf("`n}")
if ($idx -lt 0) { throw "ModelShapes.java 结构不符合预期" }
$head = $text.Substring(0, $idx)          # 已以换行结尾
$newText = $head + ($shapeEntries -join [Environment]::NewLine) + '}' + [Environment]::NewLine
[System.IO.File]::WriteAllText($shapesPath, $newText, $utf8NoBom)

# 头部注释同步成两批素材
$text2 = [System.IO.File]::ReadAllText($shapesPath)
$text2 = $text2.Replace('由 tools/import_bbmodels.ps1 依据 授权模型20261201 下的 bbmodel 自动生成，请勿手改。',
	'由 tools/import_bbmodels*.ps1 依据 授权模型20261201 / 授权模型20261202 下的 bbmodel 自动生成，请勿手改。')
[System.IO.File]::WriteAllText($shapesPath, $text2, $utf8NoBom)

# ---- 7) 每方块一个 Java 类 ----
foreach ($m in $models) {
	$jb = New-Object System.Text.StringBuilder
	[void]$jb.AppendLine('package com.mzycab.mzyctransit.block;')
	[void]$jb.AppendLine('')
	[void]$jb.AppendLine('import com.mojang.serialization.MapCodec;')
	[void]$jb.AppendLine('import net.minecraft.world.level.block.HorizontalDirectionalBlock;')
	[void]$jb.AppendLine('import net.minecraft.world.level.block.state.BlockBehaviour;')
	[void]$jb.AppendLine('')
	[void]$jb.AppendLine('/** ' + $m.zh + '，模型与碰撞箱来自 ' + $m.id + '.bbmodel。 */')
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
	[System.IO.File]::WriteAllText((Join-Path $javaBlockDir ($m.cls + '.java')), $jb.ToString(), $utf8NoBom)
}

$report | Format-Table -AutoSize | Out-String -Width 200 | Write-Output
