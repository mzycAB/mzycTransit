# 生成红绿灯倒计时资源（v3：数码管与灯体拆分 + multipart 组合，降低烘焙开销）
#   1) LED 段贴图：绿（seg_green）/红（seg_red）
#   2) 从 88 模板提取 14 段，按七段码删段拼出「纯数码管模型」：
#      绿灯 10→01（10 个，绿字）、红灯 15→01（15 个，红字）。模型里只有 7 段以内的数码管元素，
#      不再复制 140 元素的灯体——旧方案每个组合模型约 180 KB，25 个合计 4.5 MB、烘焙后约 1.6 万个元素。
#   3) blockstate 改成 multipart：灯镜模型（off/green/yellow/red）+ 对应数码管模型拼接，
#      视觉与旧版完全一致，资源体积从 4.5 MB 降到约 0.1 MB，烘焙元素从约 1.7 万降到约 1.3 千。
#   4) 镜像修正（沿用 v2）：玩家看灯正面时模型 +X 在玩家左侧——
#      十位数字放高 X 段簇（玩家左），个位放低 X 段簇；
#      段内左右按玩家视角重排：F(左上)→高X上段、B(右上)→低X上段、E(左下)→高X下段、C(右下)→低X下段
#
# 注：multipart 第一个 part 必须是熄灭态（particle 贴图为 traffic_light_c3），
#     MultiPartBakedModel 的 particleIcon 取自第一个 selector，破坏粒子颜色依赖它。
$ErrorActionPreference = 'Stop'
$root = "C:\Users\user\Desktop\5\mzycTransit-1.20.4"
$assets = "$root\src\main\resources\assets\mzyctransit"
$modelDir = "$assets\models\block"

# ---------- 1) LED 段贴图（绿/红） ----------
Add-Type -AssemblyName System.Drawing
function Lerp($a, $b, $t) { return $a + ($b - $a) * $t }
function New-SegTexture([string]$path, [int[]]$core, [int[]]$edge) {
	$bmp = New-Object System.Drawing.Bitmap 16, 16
	for ($y = 0; $y -lt 16; $y++) {
		for ($x = 0; $x -lt 16; $x++) {
			$dx = ($x + 0.5) / 16 - 0.5; $dy = ($y + 0.5) / 16 - 0.5
			$d = [math]::Sqrt($dx * $dx + $dy * $dy) / 0.707
			$r = [int][math]::Round((Lerp $core[0] $edge[0] $d))
			$g = [int][math]::Round((Lerp $core[1] $edge[1] $d))
			$b = [int][math]::Round((Lerp $core[2] $edge[2] $d))
			$bmp.SetPixel($x, $y, [System.Drawing.Color]::FromArgb(255, $r, $g, $b))
		}
	}
	$bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
	$bmp.Dispose()
}
New-SegTexture "$assets\textures\block\traffic_light_c3_seg_green.png" @(90, 255, 120) @(30, 220, 70)
New-SegTexture "$assets\textures\block\traffic_light_c3_seg_red.png" @(255, 90, 70) @(225, 45, 25)
Remove-Item -LiteralPath "$assets\textures\block\traffic_light_c3_seg.png" -Force -ErrorAction SilentlyContinue
Write-Output "textures: seg_green + seg_red written"

# ---------- 2) 提取 88 模板段（物理分类） ----------
$tmplCandidates = @(
	"C:\Users\user\Desktop\5\traffic_light_c3_88.json",
	"C:\Users\user\Desktop\5\授权模型20261201\traffic_light_c3_88.json",
	"$root\tools\template\traffic_light_c3_88.json"
)
$tmplPath = $tmplCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $tmplPath) { throw "找不到 88 模板 traffic_light_c3_88.json（试过：$($tmplCandidates -join ' / ')）" }
Write-Output "template: $tmplPath"
$tmpl = Get-Content -LiteralPath $tmplPath -Raw | ConvertFrom-Json
$segs = @($tmpl.elements | Where-Object { $_.faces.north -and $_.faces.north.texture -eq "#seg" })
if ($segs.Count -ne 14) { throw "88 模板段数量不是 14：$($segs.Count)" }

function Normalize([object]$e) {
	$a = @([double]$e.from[0], [double]$e.from[1], [double]$e.from[2])
	$b = @([double]$e.to[0], [double]$e.to[1], [double]$e.to[2])
	$from = @([math]::Min($a[0], $b[0]), [math]::Min($a[1], $b[1]), [math]::Min($a[2], $b[2]))
	$to = @([math]::Max($a[0], $b[0]), [math]::Max($a[1], $b[1]), [math]::Max($a[2], $b[2]))
	return [pscustomobject]@{ from = $from; to = $to; shade = $false; faces = $e.faces }
}

# 物理分类：digitL = 低 X 簇（玩家右），digitR = 高 X 簇（玩家左）
$segMap = @{}
$horizXc = @{ 'L' = @(); 'R' = @() }
foreach ($e in $segs) {
	$n = Normalize $e
	$w = $n.to[0] - $n.from[0]; $h = $n.to[1] - $n.from[1]
	$xc = ($n.from[0] + $n.to[0]) / 2; $yc = ($n.from[1] + $n.to[1]) / 2
	$digit = if ($xc -lt 8.05) { 'L' } else { 'R' }
	if ($w -gt $h) {
		$horizXc[$digit] += $xc
		if ($yc -gt 9.0) { $name = 'A' } elseif ($yc -gt 6.5) { $name = 'G' } else { $name = 'D' }
	} else {
		$name = $null
	}
	if ($name) { $segMap["$digit`_$name"] = $n }
}
foreach ($e in $segs) {
	$n = Normalize $e
	$w = $n.to[0] - $n.from[0]; $h = $n.to[1] - $n.from[1]
	if ($w -le $h) {
		$xc = ($n.from[0] + $n.to[0]) / 2; $yc = ($n.from[1] + $n.to[1]) / 2
		$digit = if ($xc -lt 8.05) { 'L' } else { 'R' }
		$center = ($horizXc[$digit] | Measure-Object -Average).Average
		$side = if ($xc -gt $center) { 'highX' } else { 'lowX' }   # 高X=玩家左，低X=玩家右
		if ($yc -gt 7.95) { $name = if ($side -eq 'highX') { 'B' } else { 'F' } }
		else { $name = if ($side -eq 'highX') { 'C' } else { 'E' } }
		$segMap["$digit`_$name"] = $n
	}
}
Write-Output ("segments classified: " + $segMap.Count + " / 14")
if ($segMap.Count -ne 14) { throw "段分类不完整" }

# ---------- 3) 七段码表（观察者视角）→ 物理段 ----------
# 观察者：左=高X、右=低X、上=高Y。
#   十位 → digitR 簇（玩家左），个位 → digitL 簇（玩家右）
#   F(观察者左上)→高X上段(phys B)、B(观察者右上)→低X上段(phys F)
#   E(观察者左下)→高X下段(phys C)、C(观察者右下)→低X下段(phys E)
$patterns = @{
	'0' = @('A', 'B', 'C', 'D', 'E', 'F')
	'1' = @('B', 'C')
	'2' = @('A', 'B', 'D', 'E', 'G')
	'3' = @('A', 'B', 'C', 'D', 'G')
	'4' = @('B', 'C', 'F', 'G')
	'5' = @('A', 'C', 'D', 'F', 'G')
	'6' = @('A', 'C', 'D', 'E', 'F', 'G')
	'7' = @('A', 'B', 'C')
	'8' = @('A', 'B', 'C', 'D', 'E', 'F', 'G')
	'9' = @('A', 'B', 'C', 'D', 'F', 'G')
}
$letterMap = @{ 'A' = 'A'; 'G' = 'G'; 'D' = 'D'; 'F' = 'B'; 'B' = 'F'; 'E' = 'C'; 'C' = 'E' }

function DigitsFor([int]$n) {
	$s = '{0:d2}' -f $n
	return @([string]$s[0], [string]$s[1])
}

# ---------- 4) 纯数码管模型（只含段元素，不含灯体） ----------
function BuildDigitModel([int]$n, [string]$outName, [string]$segTex) {
	$d = DigitsFor $n
	$keys = @($patterns[$d[0]] | ForEach-Object { "R_$($letterMap[$_])" }) +
			@($patterns[$d[1]] | ForEach-Object { "L_$($letterMap[$_])" })
	$list = New-Object System.Collections.Generic.List[object]
	# 数码管与圆圈灯镜片保持同面同厚（z 12.9→12.91，0.01 厚）：模板里的 12.9→12.99 是 0.09 厚
	foreach ($k in $keys) {
		$seg = $segMap[$k]
		$list.Add([pscustomobject]@{
				from  = @($seg.from[0], $seg.from[1], 12.9)
				to    = @($seg.to[0], $seg.to[1], 12.91)
				shade = $seg.shade
				faces = $seg.faces
			})
	}
	$m = [ordered]@{
		parent   = 'minecraft:block/block'
		textures = [ordered]@{
			seg      = "mzyctransit:block/$segTex"
			particle = 'mzyctransit:block/traffic_light_c3'
		}
		elements = $list.ToArray()
	}
	[pscustomobject]$m | ConvertTo-Json -Depth 20 | Set-Content -LiteralPath "$modelDir\$outName" -Encoding utf8NoBOM
}
foreach ($n in 10..1) { BuildDigitModel $n "traffic_light_c3_digit_green_$('{0:d2}' -f $n).json" 'traffic_light_c3_seg_green' }
foreach ($n in 15..1) { BuildDigitModel $n "traffic_light_c3_digit_red_$('{0:d2}' -f $n).json" 'traffic_light_c3_seg_red' }
Write-Output "models: digit_green_10..01 (10) + digit_red_15..01 (15) written"

# ---------- 5) 删除旧的“灯体+数码管”整份复制模型 ----------
$old = @(Get-ChildItem $modelDir -File -Filter 'traffic_light_c3_*.json' |
		Where-Object { $_.Name -match 'traffic_light_c3_(green|red)_\d\d\.json$' })
foreach ($f in $old) { Remove-Item -LiteralPath $f.FullName -Force }
Write-Output ("old combined countdown models removed: " + $old.Count)

# ---------- 6) multipart blockstate ----------
$facings = @(
	@{ key = 'north'; rot = 0 },
	@{ key = 'east';  rot = 90 },
	@{ key = 'south'; rot = 180 },
	@{ key = 'west';  rot = 270 }
)
# 每个显示状态 → 参与拼接的模型（第一个是熄灭态，用来固定破坏粒子的 particleIcon）
$parts = New-Object System.Collections.Generic.List[object]
$parts.Add([pscustomobject]@{ display = 'off'; models = @('mzyctransit:block/traffic_light_c3') })
$parts.Add([pscustomobject]@{ display = 'green'; models = @('mzyctransit:block/traffic_light_c3_green') })
$parts.Add([pscustomobject]@{ display = 'yellow'; models = @('mzyctransit:block/traffic_light_c3_yellow') })
$parts.Add([pscustomobject]@{ display = 'red'; models = @('mzyctransit:block/traffic_light_c3_red') })
foreach ($n in 10..1) {
	$k = '{0:d2}' -f $n
	$parts.Add([pscustomobject]@{
			display = "green_$k"
			models  = @('mzyctransit:block/traffic_light_c3_green', "mzyctransit:block/traffic_light_c3_digit_green_$k")
		})
}
foreach ($n in 15..1) {
	$k = '{0:d2}' -f $n
	$parts.Add([pscustomobject]@{
			display = "red_$k"
			models  = @('mzyctransit:block/traffic_light_c3_red', "mzyctransit:block/traffic_light_c3_digit_red_$k")
		})
}

foreach ($bsName in @('traffic_light_c3', 'traffic_light_c3_ew')) {
	$sb = New-Object System.Text.StringBuilder
	[void]$sb.AppendLine('{')
	[void]$sb.AppendLine('	"multipart": [')
	$lines = New-Object System.Collections.Generic.List[string]
	foreach ($f in $facings) {
		foreach ($p in $parts) {
			foreach ($mm in $p.models) {
				$rot = if ($f.rot -eq 0) { '' } else { ", `"y`": $($f.rot)" }
				$lines.Add("		{ `"when`": { `"facing`": `"$($f.key)`", `"display`": `"$($p.display)`" }, `"apply`": { `"model`": `"$mm`"$rot } }")
			}
		}
	}
	[void]$sb.AppendLine(($lines -join ",`r`n"))
	[void]$sb.AppendLine('	]')
	[void]$sb.AppendLine('}')
	Set-Content -LiteralPath "$assets\blockstates\$bsName.json" -Value $sb.ToString() -Encoding utf8NoBOM
}
$check = Get-Content -LiteralPath "$assets\blockstates\traffic_light_c3.json" -Raw | ConvertFrom-Json
Write-Output ("blockstates rewritten as multipart, parts=" + $check.multipart.Count)

# ---------- 7) 校验：blockstate 引用的模型文件都存在 ----------
$missing = @()
foreach ($bs in (Get-ChildItem "$assets\blockstates" -File -Filter 'traffic_light_c3*.json')) {
	$json = Get-Content -LiteralPath $bs.FullName -Raw | ConvertFrom-Json
	foreach ($part in $json.multipart) {
		$loc = $part.apply.model -replace '^mzyctransit:', ''
		$path = "$assets\models\$($loc -replace '/', '\').json"
		if (-not (Test-Path -LiteralPath $path)) { $missing += "$($bs.Name) -> $loc" }
	}
}
if ($missing.Count -gt 0) { throw ("blockstate 引用了不存在的模型：`n" + ($missing -join "`n")) }
Write-Output "validation: all multipart model references exist"
