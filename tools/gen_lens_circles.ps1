# 重画圆圈灯镜片：半径 = 箭头灯中心(8, y)到箭头最远端的距离 = 2.7768 单位
#   贴图 64x64 映射到镜片 6.4 单位见方 => 1 单位 = 10px，半径 2.7768 单位 = 27.768px
#   圆心放在贴图正中心 (32, 32)：北面 UV 左右翻转，居中画才不会被镜像移位，与遮罩开孔（6.0 见方、中心 8.0）四周留约 0.22 单位
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$texDir = "C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit\textures\block"
$size = 64
$radiusPx = 27.768
$centerX = 32.0
$centerY = 32.0

# 颜色沿用现有镜片：圆心偏亮、边缘偏暗（黄色为纯色）
$styles = @(
	@{ file = 'traffic_light_c3_lens_red.png';    core = @(255, 64, 44);   rim = @(255, 28, 12) },
	@{ file = 'traffic_light_c3_lens_green.png';  core = @(86, 255, 116);  rim = @(0, 224, 56) },
	@{ file = 'traffic_light_c3_lens_yellow.png'; core = @(255, 222, 74);  rim = @(255, 222, 74) }
)

function Lerp([double]$a, [double]$b, [double]$t) { return $a + ($b - $a) * $t }

foreach ($style in $styles) {
	$bmp = New-Object System.Drawing.Bitmap $size, $size
	# 4x4 超采样求覆盖率，保证硬边但边缘圆顺
	$sub = 4
	for ($py = 0; $py -lt $size; $py++) {
		for ($px = 0; $px -lt $size; $px++) {
			$inside = 0
			for ($sy = 0; $sy -lt $sub; $sy++) {
				for ($sx = 0; $sx -lt $sub; $sx++) {
					$x = $px + ($sx + 0.5) / $sub
					$y = $py + ($sy + 0.5) / $sub
					$d = [math]::Sqrt((($x - $centerX) * ($x - $centerX)) + (($y - $centerY) * ($y - $centerY)))
					if ($d -le $radiusPx) { $inside++ }
				}
			}
			$coverage = $inside / ($sub * $sub)
			if ($coverage -lt 0.5) {
				$bmp.SetPixel($px, $py, [System.Drawing.Color]::FromArgb(0, $style.rim[0], $style.rim[1], $style.rim[2]))
				continue
			}
			# 距圆心的相对半径决定明暗：0.6 以内为圆心色，向外渐暗到边缘色
			$d = [math]::Sqrt((($px + 0.5 - $centerX) * ($px + 0.5 - $centerX)) + (($py + 0.5 - $centerY) * ($py + 0.5 - $centerY)))
			$t = [math]::Max(0.0, [math]::Min(1.0, ($d / $radiusPx - 0.6) / 0.4))
			$r = [int][math]::Round((Lerp $style.core[0] $style.rim[0] $t))
			$g = [int][math]::Round((Lerp $style.core[1] $style.rim[1] $t))
			$b = [int][math]::Round((Lerp $style.core[2] $style.rim[2] $t))
			$bmp.SetPixel($px, $py, [System.Drawing.Color]::FromArgb(255, $r, $g, $b))
		}
	}
	$path = Join-Path $texDir $style.file
	$bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
	$bmp.Dispose()
	"written: $($style.file)"
}
