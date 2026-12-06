# 把圆框红绿灯「黄灯灯镜」贴图改成单一纯黄色（去掉外圈深色光晕）。
# 规则：保留原贴图的 alpha 通道（圆形轮廓、与红/绿灯完全一致），把圈内所有像素的 RGB
#       统一替换为纯黄 (255,222,74)——即原本灯芯的颜色。红/绿两张灯镜贴图不动。
# 幂等：重复运行结果相同。
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$assets = "C:\Users\user\Desktop\5\mzycTransit-1.20.4\src\main\resources\assets\mzyctransit"
$texPath = "$assets\textures\block\traffic_light_c3_lens_yellow.png"

$src = [System.Drawing.Bitmap]::FromFile($texPath)
$dst = New-Object System.Drawing.Bitmap $src.Width, $src.Height, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$flatR = 255; $flatG = 222; $flatB = 74

for ($y = 0; $y -lt $src.Height; $y++) {
	for ($x = 0; $x -lt $src.Width; $x++) {
		$c = $src.GetPixel($x, $y)
		$dst.SetPixel($x, $y, [System.Drawing.Color]::FromArgb($c.A, $flatR, $flatG, $flatB))
	}
}
$src.Dispose()
$tmp = "$texPath.tmp.png"
$dst.Save($tmp, [System.Drawing.Imaging.ImageFormat]::Png)
$dst.Dispose()
Move-Item -LiteralPath $tmp -Destination $texPath -Force

# 自检：圈内只有一种颜色，alpha 轮廓与改动前一致
$after = [System.Drawing.Bitmap]::FromFile($texPath)
$colors = New-Object 'System.Collections.Generic.HashSet[string]'
$opaque = 0; $transparent = 0
for ($y = 0; $y -lt $after.Height; $y++) {
	for ($x = 0; $x -lt $after.Width; $x++) {
		$c = $after.GetPixel($x, $y)
		if ($c.A -gt 0) { $opaque++; [void]$colors.Add("$($c.R),$($c.G),$($c.B)") } else { $transparent++ }
	}
}
$after.Dispose()
Write-Output ("yellow lens flattened: 不透明像素 $opaque / 透明 $transparent，圈内颜色种类 " + $colors.Count + " -> " + (($colors | Select-Object -First 3) -join ' | '))
if ($colors.Count -ne 1) { throw "黄灯贴图仍有多种颜色（$($colors.Count) 种）" }
