# MC 方块模型 JSON -> Blockbench .bbmodel（支持多张贴图）
# 用法: .\mc2bbmodel.ps1 -Model <json> -Assets <assets根> -Out <bbmodel>
param(
    [Parameter(Mandatory = $true)][string]$Model,
    [Parameter(Mandatory = $true)][string]$Assets,
    [Parameter(Mandatory = $true)][string]$Out
)

$ErrorActionPreference = 'Stop'

$json = Get-Content -Raw $Model | ConvertFrom-Json

$tw = 16; $th = 16
if ($json.texture_size) { $tw = [int]$json.texture_size[0]; $th = [int]$json.texture_size[1] }
$uvScale = $tw / 16.0

function N([double]$v) { [math]::Round($v, 4) }

# ---- 收集贴图（排除 particle） ----
$texEntries = @()
$texIndex = @{}
$k = 0
foreach ($p in $json.textures.PSObject.Properties) {
    if ($p.Name -eq 'particle') { continue }
    $ref = [string]$p.Value
    if ($ref -notmatch '^([a-z0-9_]+):(.+)$') { continue }
    $ns = $matches[1]; $path = $matches[2]
    $png = Join-Path $Assets (Join-Path $ns 'textures')
    $png = Join-Path $png ($path + '.png')
    if (-not (Test-Path -LiteralPath $png)) { throw "texture missing: $png" }
    $texIndex[$p.Name] = $k
    $texEntries += [ordered]@{
        path          = ''
        name          = (Split-Path $png -Leaf)
        folder        = 'block'
        namespace     = $ns
        id            = "$k"
        particle      = $false
        render_mode   = 'default'
        render_sides  = 'auto'
        frame_time    = 1
        frame_order_type = 'loop'
        frame_order   = ''
        frame_interpolate = $false
        visible       = $true
        internal      = $true
        saved         = $false
        uuid          = ('4c5d6e7f-8a9b-4c1d-8e3f-4a5b6c7d8e{0}' -f $k)
        relative_path = ''
        source        = 'data:image/png;base64,' + [Convert]::ToBase64String([System.IO.File]::ReadAllBytes($png))
    }
    $k++
}

# ---- 元素 ----
$els = New-Object System.Collections.ArrayList
$uuids = New-Object System.Collections.ArrayList
$i = 0
foreach ($e in @($json.elements)) {
    $uuid = ('ab12cd' + $i.ToString('00') + '-0000-4000-8000-' + $i.ToString('000000000000'))
    $uuids.Add($uuid) | Out-Null
    $faces = [ordered]@{}
    foreach ($fn in @('north', 'east', 'south', 'west', 'up', 'down')) {
        $f = $e.faces.$fn
        if ($null -eq $f) { continue }
        $uv = @($f.uv)
        $ti = 0
        if ($f.texture -and $texIndex.ContainsKey(($f.texture -replace '^#', ''))) { $ti = $texIndex[($f.texture -replace '^#', '')] }
        $faces[$fn] = [ordered]@{
            uv      = @((N ([double]$uv[0] * $uvScale)), (N ([double]$uv[1] * $uvScale)), (N ([double]$uv[2] * $uvScale)), (N ([double]$uv[3] * $uvScale)))
            texture = $ti
        }
    }
    $els.Add([ordered]@{
        name                  = "part_$i"
        box_uv                = $false
        rescale               = $false
        locked                = $false
        light_emission        = 0
        render_order          = 'default'
        allow_mirror_modeling = $true
        from                  = @((N ([double]$e.from[0])), (N ([double]$e.from[1])), (N ([double]$e.from[2])))
        to                    = @((N ([double]$e.to[0])), (N ([double]$e.to[1])), (N ([double]$e.to[2])))
        autouv                = 0
        color                 = 0
        origin                = @(0, 0, 0)
        faces                 = $faces
        type                  = 'cube'
        uuid                  = $uuid
    }) | Out-Null
    $i++
}

function Disp($d) {
    [ordered]@{
        rotation    = if ($d -and $d.rotation) { @($d.rotation) } else { @(0, 0, 0) }
        translation = if ($d -and $d.translation) { @($d.translation) } else { @(0, 0, 0) }
        scale       = if ($d -and $d.scale) { @($d.scale) } else { @(1, 1, 1) }
    }
}

$disp = [ordered]@{}
foreach ($dk in @('gui', 'ground', 'fixed', 'thirdperson_righthand', 'thirdperson_lefthand', 'firstperson_righthand', 'firstperson_lefthand', 'head')) {
    $disp[$dk] = Disp ($json.display.$dk)
}

$name = [System.IO.Path]::GetFileNameWithoutExtension($Model)
$bb = [ordered]@{
    meta       = [ordered]@{ format_version = '4.10'; model_format = 'java_block'; box_uv = $false }
    name       = $name
    resolution = [ordered]@{ width = $tw; height = $th }
    elements   = $els
    outliner   = $uuids
    textures   = $texEntries
    display    = $disp
    uuid       = 'c0ffee00-1234-4321-8765-abcdefabcdef'
}

[System.IO.File]::WriteAllText($Out, ($bb | ConvertTo-Json -Depth 12 -Compress), (New-Object System.Text.UTF8Encoding($false)))
"$name -> $Out (elements=$($els.Count), textures=$($texEntries.Count))"
