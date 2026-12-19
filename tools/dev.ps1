# Helper functions for building and testing PiePlayer. Dot-source this file.
$global:Phone = Split-Path -Parent $PSScriptRoot
$global:Root = Split-Path -Parent $Phone
$global:Sdk = "$env:LOCALAPPDATA\Android\Sdk"
$global:Adb = "$Sdk\platform-tools\adb.exe"
$global:Shots = "$Root\work-screenshots"
$global:Pkg = "app.pieplayer.phone"
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
if (-not $global:Dev) { $global:Dev = "emulator-5554" }
New-Item -ItemType Directory -Force $Shots | Out-Null

function A { & $Adb -s $Dev @args }
function Sh { & $Adb -s $Dev shell @args }

function Build-App([string]$task = ":app:assembleDebug") {
    $out = cmd /c "`"$Phone\gradlew.bat`" -p `"$Phone`" $task --console=plain 2>&1"
    $code = $LASTEXITCODE
    $src = "file:///" + ($Phone -replace '\\', '/') + "/app/src/main/java/app/pieplayer/phone/"
    $out | Select-String '^e: |error:|FAILED|went wrong|BUILD' | ForEach-Object { $_.Line -replace [regex]::Escape($src), '' } | Select-Object -First 40
    return
}

function Install-App([string]$variant = "debug") {
    $apk = Get-ChildItem "$Phone\app\build\outputs\apk\$variant" -Filter "*x86_64*.apk" | Select-Object -First 1
    A install -r $apk.FullName | Select-Object -Last 1
}

function Shot([string]$name) {
    $f = "$Shots\$name.png"
    A exec-out screencap -p > $null
    cmd /c "`"$Adb`" -s $Dev exec-out screencap -p > `"$f`""
    # also write a small copy for quick review
    Add-Type -AssemblyName System.Drawing
    $small = "$Shots\small"; New-Item -ItemType Directory -Force $small | Out-Null
    $img = [System.Drawing.Image]::FromFile($f)
    $scale = 760.0 / [Math]::Max($img.Width, $img.Height)
    $bmp = New-Object System.Drawing.Bitmap ([int]($img.Width * $scale)), ([int]($img.Height * $scale))
    $g = [System.Drawing.Graphics]::FromImage($bmp); $g.InterpolationMode = 'HighQualityBicubic'
    $g.DrawImage($img, 0, 0, $bmp.Width, $bmp.Height); $g.Dispose(); $img.Dispose()
    $bmp.Save("$small\$name.png", [System.Drawing.Imaging.ImageFormat]::Png); $bmp.Dispose()
    "$small\$name.png"
}

function Tap([int]$x, [int]$y) { Sh input tap $x $y }
function Logcat-App([int]$lines = 30, [string]$extra = 'ZZZZ') { A logcat -d -t 3000 | Select-String "PieEngine|PieService|E AndroidRuntime|FATAL EXCEPTION|$extra" | Select-Object -Last $lines | ForEach-Object { $l = $_.Line; if ($l.Length -gt 260) { $l.Substring(0,260) } else { $l } } }
# UI helpers: find a node's centre by text or content-desc from a UI dump, and tap it.
function Ui-Dump { Sh uiautomator dump /sdcard/ui.xml 2>&1 | Out-Null; [xml](A exec-out cat /sdcard/ui.xml | Out-String) }
function Ui-Find([string]$label, [switch]$Contains) {
    $x = Ui-Dump
    $nodes = $x.SelectNodes('//node') | Where-Object { if ($Contains) { $_.text -like "*$label*" -or $_.'content-desc' -like "*$label*" } else { $_.text -eq $label -or $_.'content-desc' -eq $label } }
    $n = $nodes | Select-Object -First 1
    if (-not $n) { return $null }
    $m = [regex]::Match($n.bounds, '\[(\d+),(\d+)\]\[(\d+),(\d+)\]')
    [pscustomobject]@{ X = ([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2; Y = ([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2; Bounds = $n.bounds }
}
function Ui-Tap([string]$label, [switch]$Contains) { $p = Ui-Find $label -Contains:$Contains; if ($p) { Sh input tap ([int]$p.X) ([int]$p.Y); "tapped '$label' at $([int]$p.X),$([int]$p.Y)" } else { "NOT FOUND: $label" } }
function Ui-Texts { $x = Ui-Dump; ($x.SelectNodes('//node') | ForEach-Object { if ($_.text) { $_.text } elseif ($_.'content-desc') { "[" + $_.'content-desc' + "]" } } | Where-Object { $_ }) -join ' | ' }
function Open-File([string]$devicePath, [string]$mime = "video/*") { Sh am start -a android.intent.action.VIEW -d "file://$devicePath" -t $mime -n "$Pkg/app.pieplayer.phone.ui.MainActivity" | Out-Null }
function Screen-Size { $l = (Sh dumpsys window displays | Select-String 'cur=(\d+)x(\d+)' | Select-Object -First 1); $m = [regex]::Match($l.Line, 'cur=(\d+)x(\d+)'); [pscustomobject]@{ W = [int]$m.Groups[1].Value; H = [int]$m.Groups[2].Value } }
function Show-Controls { $s = Screen-Size; Sh input tap ([int]($s.W/2)) ([int]($s.H*0.3)) }
function Controls-On { if (-not (Ui-Find "Lock screen")) { Show-Controls; Start-Sleep -Milliseconds 700 } }
# Tile several screenshots into one review image.
function Sheet([string[]]$names, [int]$cols = 2, [int]$cell = 620) {
    Add-Type -AssemblyName System.Drawing
    $imgs = $names | ForEach-Object { [System.Drawing.Image]::FromFile("$Shots\$_.png") }
    $scaled = $imgs | ForEach-Object { $s = [double]$cell / [Math]::Max($_.Width, $_.Height); [pscustomobject]@{ I = $_; W = [int]($_.Width * $s); H = [int]($_.Height * $s) } }
    $rows = [Math]::Ceiling($names.Count / $cols)
    $rowH = @(); for ($r = 0; $r -lt $rows; $r++) { $rowH += (($scaled | Select-Object -Skip ($r * $cols) -First $cols | Measure-Object H -Maximum).Maximum + 26) }
    $colW = ($scaled | Measure-Object W -Maximum).Maximum + 8
    $bmp = New-Object System.Drawing.Bitmap ([int]($colW * $cols)), ([int](($rowH | Measure-Object -Sum).Sum))
    $g = [System.Drawing.Graphics]::FromImage($bmp); $g.Clear([System.Drawing.Color]::FromArgb(40, 40, 40)); $g.InterpolationMode = 'HighQualityBicubic'
    $font = New-Object System.Drawing.Font 'Arial', 11; $y = 0
    for ($i = 0; $i -lt $names.Count; $i++) {
        $r = [Math]::Floor($i / $cols); $c = $i % $cols
        if ($c -eq 0 -and $i -gt 0) { $y += $rowH[$r - 1] }
        $g.DrawString($names[$i], $font, [System.Drawing.Brushes]::White, [single]($c * $colW + 4), [single]($y + 3))
        $g.DrawImage($scaled[$i].I, [int]($c * $colW + 4), [int]($y + 24), $scaled[$i].W, $scaled[$i].H)
    }
    $g.Dispose(); $imgs | ForEach-Object { $_.Dispose() }
    $out = "$Shots\small\sheet.png"; $bmp.Save($out, [System.Drawing.Imaging.ImageFormat]::Png); $bmp.Dispose(); $out
}
# Tap a player control reliably: controls auto-hide after 3.5 s, so find and tap within one UI dump.
function Tap-Control([string]$label) {
    for ($i = 0; $i -lt 3; $i++) {
        $p = Ui-Find $label
        if ($p) { Sh input tap ([int]$p.X) ([int]$p.Y); return "tapped $label" }
        Show-Controls; Start-Sleep -Milliseconds 350
    }
    "NOT FOUND: $label"
}
function Session-State { $l = (Sh dumpsys media_session | Select-String "state=PlaybackState" | Select-Object -First 1).Line; if ($l -match "state=(\w+)\((\d+)\), position=(\d+)") { "$($Matches[1]) pos=$([int]($Matches[3]/1000))s" } else { "none: $l" } }
function Launch-App { Sh monkey -p $Pkg -c android.intent.category.LAUNCHER 1 2>&1 | Out-Null }
function Pause-Player { Sh input keyevent 127; Start-Sleep -Milliseconds 700 }
function Play-Player { Sh input keyevent 126; Start-Sleep -Milliseconds 400 }
function Final-Mode { $global:Shots = "$Root\handover-screenshots"; New-Item -ItemType Directory -Force $global:Shots | Out-Null }
function Alive { $j = Start-Job { param($a,$d) & $a -s $d shell echo alive } -ArgumentList $Adb,$Dev; $ok = [bool](Wait-Job $j -Timeout 12); if (-not $ok) { Stop-Job $j }; $ok }
function Reset-App { Sh am force-stop $Pkg; Start-Sleep -Seconds 1; Sh input keyevent 3; Start-Sleep -Milliseconds 500; Launch-App; Start-Sleep -Seconds 3 }
function Brightness([string]$name) {
    Add-Type -AssemblyName System.Drawing
    $img = [System.Drawing.Bitmap]::FromFile("$Shots\small\$name.png"); $sum = 0; $n = 0
    for ($x = 20; $x -lt $img.Width; $x += 37) { for ($y = 20; $y -lt $img.Height; $y += 29) { $c = $img.GetPixel($x, $y); $sum += ($c.R + $c.G + $c.B) / 3; $n++ } }
    $img.Dispose(); [int]($sum / $n)
}
# Enter picture-in-picture, expand it again, and report whether the picture is back and controls respond.
function Pip-Test([string]$label) {
    Pause-Player; Start-Sleep -Milliseconds 500
    $p = Ui-Find "Picture-in-picture"; if (-not $p) { Start-Sleep 1; $p = Ui-Find "Picture-in-picture" }
    if (-not $p) { return "$label : SKIPPED (button not found)" }
    Sh input tap ([int]$p.X) ([int]$p.Y); Start-Sleep -Seconds 2; Play-Player; Start-Sleep -Seconds 2
    $b = (Sh dumpsys activity activities | Select-String 'mBounds=Rect\((\d+), (\d+) - (\d+), (\d+)\)' | ForEach-Object { $_.Matches[0].Value } | Where-Object { $_ -match 'Rect\((\d+), (\d+) - (\d+), (\d+)\)' -and ([int]$Matches[3] - [int]$Matches[1]) -lt 900 -and [int]$Matches[2] -lt 2400 } | Select-Object -First 1)
    if (-not $b) { return "$label : SKIPPED (did not enter small window)" }
    $m = [regex]::Match($b, 'Rect\((\d+), (\d+) - (\d+), (\d+)\)'); $cx = [int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value)/2); $cy = [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value)/2)
    Sh input tap $cx $cy; Start-Sleep -Milliseconds 900; Sh input tap $cx $cy; Start-Sleep -Seconds 4
    if (-not (Alive)) { return "$label : EMULATOR NOT ANSWERING" }
    Shot "pip-check" | Out-Null; $bright = Brightness "pip-check"
    $s = Screen-Size; Sh input tap ([int]($s.W/2)) ([int]($s.H*0.3)); Start-Sleep -Milliseconds 300
    $controls = [bool](Ui-Find "Lock screen")
    if (-not $controls) { Sh input tap ([int]($s.W/2)) ([int]($s.H*0.3)); Start-Sleep -Milliseconds 300; $controls = [bool](Ui-Find "Lock screen") }
    $verdict = if ($bright -gt 12 -and $controls) { "OK" } else { "FAILED" }
    "$label : $verdict (picture brightness $bright, controls respond $controls, screen $($s.W)x$($s.H))"
}
