# 生成 traffic_light_c3 的“88”数码管模型 JSON（不进 mod，仅放到模组根目录）
# 结构：原熄灭态 c3 模型全部元素 + 中灯位两个 7 段数码管"8"（14 块薄片段）
# 段几何：段厚 t=0.45，数字宽 2.4、高 4.4，两数字并排居中于灯孔（圆心 x=8.05, y=8）
# 深度 z 9.6~9.7：位于灯框正面(9.7)之前、灯镜面片(约 z=10)之前
# 贴图：引用 mzyctransit:block/traffic_light_c3_seg（16x16 亮红 LED 段贴图，随本脚本生成到根目录）
Add-Type -AssemblyName System.Drawing
$ErrorActionPreference = 'Stop'
$root = "C:\Users\user\Desktop\5\mzycTransit-1.20.4"

# ---------- 1) LED 段贴图 ----------
$bmp = New-Object System.Drawing.Bitmap 16, 16
for ($y = 0; $y -lt 16; $y++) {
	for ($x = 0; $x -lt 16; $x++) {
		# 亮红 LED：中心亮核，边缘略深
		$dx = ($x + 0.5) / 16 - 0.5; $dy = ($y + 0.5) / 16 - 0.5
		$d = [math]::Sqrt($dx * $dx + $dy * $dy) / 0.707
		$r = [int][math]::Round(255 - 35 * $d)
		$g = [int][math]::Round(90 - 45 * $d)
		$b = [int][math]::Round(70 - 40 * $d)
		$bmp.SetPixel($x, $y, [System.Drawing.Color]::FromArgb(255, $r, $g, $b))
	}
}
$bmp.Save("$root\traffic_light_c3_seg.png", [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()
Write-Output "texture: traffic_light_c3_seg.png (root)"

# ---------- 2) 模型 JSON ----------
$m = Get-Content -LiteralPath "$root\src\main\resources\assets\mzyctransit\models\block\traffic_light_c3.json" -Raw | ConvertFrom-Json
$m.textures | Add-Member -NotePropertyName "seg" -NotePropertyValue "mzyctransit:block/traffic_light_c3_seg"

# 段参数
$w = 2.4; $h = 4.4; $t = 0.45
$z0 = 9.6; $z1 = 9.7
$yTop = 10.2; $yBot = 5.8; $yMid = ($yTop + $yBot) / 2
$digitX = @(5.45, 8.25)   # 两个数字的左缘（总宽 2.4+0.4+2.4=5.2，居中于 8.05）

function Seg([double]$x0, [double]$y0, [double]$x1, [double]$y1) {
	return [pscustomobject]@{
		from  = @([math]::Round($x0, 4), [math]::Round($y0, 4), $z0)
		to    = @([math]::Round($x1, 4), [math]::Round($y1, 4), $z1)
		shade = $false
		faces = [pscustomobject]@{
			north = [pscustomobject]@{ uv = @(0, 0, 16, 16); texture = "#seg" }
			east  = [pscustomobject]@{ uv = @(0, 0, 16, 16); texture = "#seg" }
			south = [pscustomobject]@{ uv = @(0, 0, 16, 16); texture = "#seg" }
			west  = [pscustomobject]@{ uv = @(0, 0, 16, 16); texture = "#seg" }
			up    = [pscustomobject]@{ uv = @(0, 0, 16, 16); texture = "#seg" }
			down  = [pscustomobject]@{ uv = @(0, 0, 16, 16); texture = "#seg" }
		}
	}
}

$segs = New-Object System.Collections.Generic.List[object]
foreach ($x0 in $digitX) {
	# A 顶、G 中、D 底（横段）
	$segs.Add((Seg ($x0 + $t) $yTop ($x0 + $w - $t) ($yTop + $t)))
	$segs.Add((Seg ($x0 + $t) ($yMid - $t / 2) ($x0 + $w - $t) ($yMid + $t / 2)))
	$segs.Add((Seg ($x0 + $t) ($yBot - $t) ($x0 + $w - $t) $yBot))
	# F 左上、B 右上、E 左下、C 右下（竖段）
	$segs.Add((Seg $x0 ($yTop + $t) ($x0 + $t) ($yMid - $t / 2)))
	$segs.Add((Seg ($x0 + $w - $t) ($yTop + $t) ($x0 + $w) ($yMid - $t / 2)))
	$segs.Add((Seg $x0 ($yMid + $t / 2) ($x0 + $t) ($yBot - $t)))
	$segs.Add((Seg ($x0 + $w - $t) ($yMid + $t / 2) ($x0 + $w) ($yBot - $t)))
}
$m.elements = @($m.elements) + $segs.ToArray()

$out = "$root\traffic_light_c3_88.json"
$m | ConvertTo-Json -Depth 20 | Set-Content -LiteralPath $out -Encoding utf8NoBOM
$check = Get-Content -LiteralPath $out -Raw | ConvertFrom-Json
Write-Output ("model: traffic_light_c3_88.json (root), elements=" + $check.elements.Count + " textures.seg=" + $check.textures.seg)
