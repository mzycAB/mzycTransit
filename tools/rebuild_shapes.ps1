# ============================================================
#  重建 ModelShapes.java：碰撞箱 = 建模的真实包围盒（不再裁剪到 0..16）
#
#  为什么要改：以前把每个 cube 的包围盒裁剪到方块格 0..16 内，导致红绿灯、弯杆、
#  横臂这些“伸出方块格”的部分只渲染、不参与碰撞；在 Voxy 这类按区块/按格烘焙几何的
#  LOD 渲染器里，超出本格的那截还会被切掉。现在碰撞箱与建模严格一致（允许负值、
#  允许超过 16），选中轮廓、碰撞、破坏粒子范围都跟着建模走。
#
#  数据来源：直接读 assets/mzyctransit/models/block/*.json（即真正参与渲染的模型），
#  所以形状与画面必定一致；不依赖已移走的 bbmodel 素材包。
#
#  用法：pwsh tools/rebuild_shapes.ps1
# ============================================================
#Requires -Version 7
$ErrorActionPreference = 'Stop'

# 项目根按脚本位置推（tools 的上一级），1.20.1 / 1.20.4 两个工程都能直接用
$root      = Split-Path -Parent $PSScriptRoot
$assetRoot = Join-Path $root 'src\main\resources\assets\mzyctransit'
$modelDir  = Join-Path $assetRoot 'models\block'
$javaDir   = Join-Path $root 'src\main\java\com\mzycab\mzyctransit\block'
$inv       = [System.Globalization.CultureInfo]::InvariantCulture
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Fmt([double]$v, [int]$dec = 4) {
	$r = [math]::Round($v, $dec)
	if ([math]::Abs($r - [math]::Round($r)) -lt 0.0000001) { return ([long][math]::Round($r)).ToString($inv) }
	return $r.ToString(('0.' + ('#' * $dec)), $inv)
}

# JSON 元素 rotation -> 8 角包围盒（像素坐标，未裁剪）
function RotBox($f, $t, $axis, $angle, $origin) {
	$rx = 0.0; $ry = 0.0; $rz = 0.0
	$ox = $origin[0]; $oy = $origin[1]; $oz = $origin[2]
	if ($angle -ne 0) {
		switch ($axis) {
			'x' { $rx = $angle }
			'y' { $ry = $angle }
			'z' { $rz = $angle }
			default { throw "未知旋转轴：$axis" }
		}
	}
	$x0 = $f[0]; $y0 = $f[1]; $z0 = $f[2]
	$x1 = $t[0]; $y1 = $t[1]; $z1 = $t[2]

	$xs = [double[]]@(); $ys = [double[]]@(); $zs = [double[]]@()
	foreach ($x in @($x0, $x1)) {
		foreach ($y in @($y0, $y1)) {
			foreach ($z in @($z0, $z1)) {
				$px = $x; $py = $y; $pz = $z
				if ($rx -ne 0) {
					$t = [math]::PI * $rx / 180
					$dy = $py - $oy; $dz = $pz - $oz
					$py = $oy + $dy * [math]::Cos($t) - $dz * [math]::Sin($t)
					$pz = $oz + $dy * [math]::Sin($t) + $dz * [math]::Cos($t)
				}
				if ($ry -ne 0) {
					$t = [math]::PI * $ry / 180
					$dz = $pz - $oz; $dx = $px - $ox
					$pz = $oz + $dz * [math]::Cos($t) - $dx * [math]::Sin($t)
					$px = $ox + $dz * [math]::Sin($t) + $dx * [math]::Cos($t)
				}
				if ($rz -ne 0) {
					$t = [math]::PI * $rz / 180
					$dx = $px - $ox; $dy = $py - $oy
					$px = $ox + $dx * [math]::Cos($t) - $dy * [math]::Sin($t)
					$py = $oy + $dx * [math]::Sin($t) + $dy * [math]::Cos($t)
				}
				$xs += $px; $ys += $py; $zs += $pz
			}
		}
	}
	return @(
		($xs | Measure-Object -Minimum).Minimum, ($xs | Measure-Object -Maximum).Maximum,
		($ys | Measure-Object -Minimum).Minimum, ($ys | Measure-Object -Maximum).Maximum,
		($zs | Measure-Object -Minimum).Minimum, ($zs | Measure-Object -Maximum).Maximum)
}

$models = @(
	[ordered]@{ id = 'bd_pole_1';        field = 'BD_POLE_1';       zh = '粗灰色圆杆' }
	[ordered]@{ id = 'bd_pole_2';        field = 'BD_POLE_2';       zh = '细灰色杆' }
	[ordered]@{ id = 'bd_pole_3';        field = 'BD_POLE_3';       zh = '细灰色弯杆'; subdiv = 8 }
	[ordered]@{ id = 'bd_pole_5';        field = 'BD_POLE_5';       zh = '细灰色横杆' }
	[ordered]@{ id = 'bd_pole_7';        field = 'BD_POLE_7';       zh = '细灰色横臂（支架）' }
	[ordered]@{ id = 'bd_pole_9';        field = 'BD_POLE_9';       zh = '粗灰色横臂（支架）' }
	[ordered]@{ id = 'bd_pole_20';       field = 'BD_POLE_20';      zh = '粗灰色圆杆（底座）' }
	[ordered]@{ id = 'bd_pole_21';       field = 'BD_POLE_21';      zh = '粗灰色圆杆（半砖）' }
	[ordered]@{ id = 'bd_pole_2_base';   field = 'BD_POLE_2_BASE';  zh = '细灰色杆（底座）' }
	[ordered]@{ id = 'bd_pole_2_slab';   field = 'BD_POLE_2_SLAB';  zh = '细灰色杆（半砖）' }
	[ordered]@{ id = 'white_pole_4c';    field = 'WHITE_POLE_4C';   zh = '灰色横杆' }
	[ordered]@{ id = 'traffic_light_c3'; field = 'TRAFFIC_LIGHT_C3'; zh = '圆框红绿灯-南北（东西/全能同形状）' }
	[ordered]@{ id = 'traffic_light_c5'; field = 'TRAFFIC_LIGHT_C5'; zh = '黄色红绿灯' }
	[ordered]@{ id = 'traffic_light_h10'; field = 'TRAFFIC_LIGHT_H10'; zh = '圆框横型红绿灯' }
	[ordered]@{ id = 'traffic_light_r2'; field = 'TRAFFIC_LIGHT_R2'; zh = '新版无框人行道红绿灯' }
	[ordered]@{ id = 'manual_button';        field = 'MANUAL_BUTTON';        zh = '手动红绿灯按钮-贴墙（未按下）' }
	[ordered]@{ id = 'manual_button_pressed'; field = 'MANUAL_BUTTON_PRESSED'; zh = '手动红绿灯按钮-贴墙（按下）' }
	[ordered]@{ id = 'manual_button_pole_thick'; field = 'MANUAL_BUTTON_POLE_THICK'; zh = '手动红绿灯按钮-粗杆（未按下）' }
	[ordered]@{ id = 'manual_button_pole_thick_pressed'; field = 'MANUAL_BUTTON_POLE_THICK_PRESSED'; zh = '手动红绿灯按钮-粗杆（按下）' }
	[ordered]@{ id = 'manual_button_pole_thin'; field = 'MANUAL_BUTTON_POLE_THIN'; zh = '手动红绿灯按钮-细杆（未按下）' }
	[ordered]@{ id = 'manual_button_pole_thin_pressed'; field = 'MANUAL_BUTTON_POLE_THIN_PRESSED'; zh = '手动红绿灯按钮-细杆（按下）' }
)

$blocks = New-Object System.Text.StringBuilder
$report = @()

foreach ($m in $models) {
	$modelPath = Join-Path $modelDir ($m.id + '.json')
	if (-not (Test-Path -LiteralPath $modelPath)) { throw "缺少模型：$modelPath" }
	$json = Get-Content -LiteralPath $modelPath -Raw | ConvertFrom-Json
	$els = @($json.elements)
	if ($els.Count -eq 0) { throw "$($m.id) 没有 elements" }

	$keys = New-Object System.Collections.Generic.HashSet[string]
	$rows = New-Object System.Collections.Generic.List[string]
	$gx0 = 1e9; $gx1 = -1e9; $gy0 = 1e9; $gy1 = -1e9; $gz0 = 1e9; $gz1 = -1e9
	$subdiv = if ($m.Keys -contains 'subdiv') { [int]$m['subdiv'] } else { 1 }
	foreach ($el in $els) {
		$fArr = @([double]$el.from[0], [double]$el.from[1], [double]$el.from[2])
		$tArr = @([double]$el.to[0], [double]$el.to[1], [double]$el.to[2])
		$axis = 'x'; $angle = 0.0; $origin = @(0.0, 0.0, 0.0)
		if ($el.rotation) {
			$axis = [string]$el.rotation.axis
			$angle = [double]$el.rotation.angle
			if ($el.rotation.origin) {
				$origin = @([double]$el.rotation.origin[0], [double]$el.rotation.origin[1], [double]$el.rotation.origin[2])
			}
		}

		$boxesEl = New-Object System.Collections.Generic.List[object]
		if ($subdiv -gt 1 -and $angle -ne 0) {
			# 斜置元素：沿旋转平面内较长的一边切成 subdiv 段，每段单独取包围盒，贴合斜杆
			$idxMap = @{ 'x' = 0; 'y' = 1; 'z' = 2 }
			$ri = $idxMap[$axis]
			$dims = @(0, 1, 2) | Where-Object { $_ -ne $ri }
			$la = $tArr[$dims[0]] - $fArr[$dims[0]]
			$lb = $tArr[$dims[1]] - $fArr[$dims[1]]
			$si = if ($la -ge $lb) { $dims[0] } else { $dims[1] }
			$w = ($tArr[$si] - $fArr[$si]) / $subdiv
			for ($i = 0; $i -lt $subdiv; $i++) {
				$f2 = @($fArr); $t2 = @($tArr)
				$f2[$si] = $fArr[$si] + $i * $w
				$t2[$si] = $fArr[$si] + ($i + 1) * $w
				$boxesEl.Add((RotBox $f2 $t2 $axis $angle $origin))
			}
		} else {
			$boxesEl.Add((RotBox $fArr $tArr $axis $angle $origin))
		}

		foreach ($b in $boxesEl) {
			$x0 = $b[0]; $x1 = $b[1]; $y0 = $b[2]; $y1 = $b[3]; $z0 = $b[4]; $z1 = $b[5]
			if (($x1 - $x0) -le 0.0009 -or ($y1 - $y0) -le 0.0009 -or ($z1 - $z0) -le 0.0009) { continue }
			$gx0 = [math]::Min($gx0, $x0); $gx1 = [math]::Max($gx1, $x1)
			$gy0 = [math]::Min($gy0, $y0); $gy1 = [math]::Max($gy1, $y1)
			$gz0 = [math]::Min($gz0, $z0); $gz1 = [math]::Max($gz1, $z1)
			$f = @((Fmt $x0), (Fmt $y0), (Fmt $z0), (Fmt $x1), (Fmt $y1), (Fmt $z1))
			if (-not $keys.Add(($f -join ' '))) { continue }
			$rows.Add('		{' + ($f -join ', ') + '},')
		}
	}

	$blocks.AppendLine(('	/** ' + $m.zh + '（' + $m.id + '.json） */'))
	$blocks.AppendLine(('	public static final double[][] ' + $m.field + ' = {'))
	foreach ($r in $rows) { $blocks.AppendLine($r) }
	$blocks.AppendLine('	};')
	$blocks.AppendLine('')

	$report += [pscustomobject]@{
		id     = $m.id
		elements = $els.Count
		boxes  = $rows.Count
		x      = ('{0}..{1}' -f (Fmt $gx0), (Fmt $gx1))
		y      = ('{0}..{1}' -f (Fmt $gy0), (Fmt $gy1))
		z      = ('{0}..{1}' -f (Fmt $gz0), (Fmt $gz1))
	}
}

$sb = New-Object System.Text.StringBuilder
[void]$sb.AppendLine('package com.mzycab.mzyctransit.block;')
[void]$sb.AppendLine('')
[void]$sb.AppendLine('/**')
[void]$sb.AppendLine(' * 碰撞箱数据，由 tools/rebuild_shapes.ps1 从 assets/mzyctransit/models/block/*.json 生成，请勿手改。')
[void]$sb.AppendLine(' * 每个 box 为 6 个像素坐标 {x0, y0, z0, x1, y1, z1}，取每个 element（含 rotation）的 8 角包围盒，')
[void]$sb.AppendLine(' * 与建模一致、不裁剪到 0..16：伸出方块格的部分同样参与碰撞与选中轮廓。')
[void]$sb.AppendLine(' * 朝向旋转在 DirectionalModelBlock 中完成。')
[void]$sb.AppendLine(' */')
[void]$sb.AppendLine('public final class ModelShapes {')
[void]$sb.AppendLine('	private ModelShapes() {')
[void]$sb.AppendLine('	}')
[void]$sb.AppendLine('')
[void]$sb.Append($blocks.ToString())
[void]$sb.AppendLine('}')

[System.IO.File]::WriteAllText((Join-Path $javaDir 'ModelShapes.java'), $sb.ToString(), $utf8NoBom)

$report | Format-Table -AutoSize | Out-String -Width 200 | Write-Output
