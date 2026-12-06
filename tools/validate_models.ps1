# ============================================================
#  自检：方块模型 / blockstate / 物品模型 / 贴图 是否自洽
#  1) 所有 JSON 可解析
#  2) elements 的 from/to、faces 的 uv/texture、rotation 的 axis/angle 合法
#  3) blockstate 引用的模型、模型引用的贴图都存在
# ============================================================
#Requires -Version 7
$ErrorActionPreference = 'Stop'

# 项目根按脚本位置推（tools 的上一级），1.20.1 / 1.20.4 两个工程都能直接用
$root      = Split-Path -Parent $PSScriptRoot
$assetRoot = Join-Path $root 'src\main\resources\assets\mzyctransit'
$blockDir  = Join-Path $assetRoot 'models\block'
$itemDir   = Join-Path $assetRoot 'models\item'
$stateDir  = Join-Path $assetRoot 'blockstates'
$texDir    = Join-Path $assetRoot 'textures\block'

$problems = @()
$checked = @{ models = 0; elements = 0; faces = 0; states = 0 }

function P([string]$msg) { $script:problems += $msg }

# ---- 贴图索引 ----
$texNames = @{}
Get-ChildItem -LiteralPath $texDir -Filter *.png | ForEach-Object { $texNames['block/' + $_.BaseName] = $true }

# ---- blockstates ----
Get-ChildItem -LiteralPath $stateDir -Filter *.json | ForEach-Object {
	$checked.states++
	$j = Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json
	if (-not $j.variants) { P("$($_.Name): 缺少 variants") }
	foreach ($k in $j.variants.PSObject.Properties.Name) {
		$v = $j.variants.$k
		$model = $v.model
		if (-not $model) { P("$($_.Name) [$k]: 缺少 model") ; continue }
		$path = ($model -replace '^mzyctransit:', '') -replace '^block/', 'block/'
		$file = Join-Path $blockDir (($model -replace '^mzyctransit:block/', '') + '.json')
		if (-not (Test-Path -LiteralPath $file)) { P("$($_.Name) [$k]: 模型不存在 $model") }
		if ($null -ne $v.y -and @(0, 90, 180, 270) -notcontains [int]$v.y) { P("$($_.Name) [$k]: y=$($v.y) 非法") }
	}
}

# ---- 物品模型 ----
Get-ChildItem -LiteralPath $itemDir -Filter *.json | ForEach-Object {
	$j = Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json
	if ($j.parent -like 'mzyctransit:block/*') {
		$f = Join-Path $blockDir ((($j.parent -replace '^mzyctransit:block/', '') + '.json'))
		if (-not (Test-Path -LiteralPath $f)) { P("$($_.Name): 父模型不存在 $($j.parent)") }
	}
}

# ---- 方块模型 ----
Get-ChildItem -LiteralPath $blockDir -Filter *.json | ForEach-Object {
	$checked.models++
	$j = Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json
	$name = $_.Name

	if (-not $j.elements) { return }
	$i = 0
	foreach ($e in $j.elements) {
		$checked.elements++
		$i++
		foreach ($k in @('from', 'to')) {
			$v = $e.$k
			if (-not $v -or $v.Count -ne 3) { P("$name 元素#$i | $k 不是 3 个数"); continue }
			foreach ($n in $v) { if ($n -isnot [double] -and $n -isnot [int] -and $n -isnot [long]) { P("$name 元素#$i | $k 含非数字 $n") } }
		}
		if ($e.rotation) {
			$r = $e.rotation
			if (-not $r.origin -or $r.origin.Count -ne 3) { P("$name 元素#$i | rotation.origin 非法") }
			if (@('x', 'y', 'z') -notcontains $r.axis) { P("$name 元素#$i | rotation.axis=$($r.axis) 非法") }
			if ($null -eq $r.angle) { P("$name 元素#$i | rotation.angle 缺失") }
			elseif ([math]::Abs([double]$r.angle) -gt 45.0001) { P("$name 元素#$i | rotation.angle=$($r.angle) 超出 ±45") }
		}
		if (-not $e.faces -or $e.faces.PSObject.Properties.Count -eq 0) { P("$name 元素#$i | faces 为空") }
		foreach ($dir in @('north', 'east', 'south', 'west', 'up', 'down')) {
			$f = $e.faces.$dir
			if (-not $f) { continue }
			$checked.faces++
			if (-not $f.texture -or -not $f.texture.StartsWith('#')) { P("$name 元素#$i/$dir | texture 非法 '$($f.texture)'") }
			if (-not $f.uv -or $f.uv.Count -ne 4) { P("$name 元素#$i/$dir | uv 不是 4 个数") ; continue }
			foreach ($n in $f.uv) {
				if ([double]$n -lt -0.0001 -or [double]$n -gt 16.0001) { P("$name 元素#$i/$dir | uv=$($n) 超出 0..16") }
			}
		}
	}
	# 贴图引用
	if (-not $j.textures) { P("$name | 缺少 textures") }
	else {
		foreach ($k in $j.textures.PSObject.Properties.Name) {
			$ref = $j.textures.$k
			if ($ref -notlike 'mzyctransit:block/*') { P("$name | 贴图 $k=$ref 不在 mzyctransit:block/ 下") ; continue }
			$key = 'block/' + ($ref -replace '^mzyctransit:block/', '')
			if (-not $texNames.ContainsKey($key)) { P("$name | 贴图文件缺失 $ref") }
		}
	}
}

Write-Output ("模型 {0} 个，元素 {1} 个，面 {2} 个，blockstate {3} 个" -f $checked.models, $checked.elements, $checked.faces, $checked.states)
if ($problems.Count -eq 0) { Write-Output '自检通过：没有发现问题' }
else { Write-Output ("发现问题 " + $problems.Count + " 条："); $problems | ForEach-Object { Write-Output ('  - ' + $_) } }
