# Watches one pack-test login: kills OUR game (javaw/java started from the resolved packtest\polymc\instances\<id>) as soon as the
# window guard reports that a window of ours was on the primary monitor (moved) or took the foreground.
# With -Probe it also ends the game once the title screen is reached and the window checks passed.
# Usage: powershell -File abort-watch.ps1 -Instance atm9 -Run p1 [-Probe]
param(
    [Parameter(Mandatory)] [string]$Instance,
    [Parameter(Mandatory)] [string]$Run,
    [switch]$Probe,
    [int]$Minutes = 45
)
$pt = (Resolve-Path $(if ($env:FCB_PACKTEST) { $env:FCB_PACKTEST } else { "$PSScriptRoot\..\..\packtest" })).Path
# the same resolved instance copy as run-pack.ps1: only game processes started from this path are killed
$inst = (Resolve-Path "$pt\polymc\instances\$Instance" -ErrorAction Stop).Path
if (-not $inst.StartsWith("$pt\polymc\instances\", [StringComparison]::OrdinalIgnoreCase)) { throw "$inst is not an instance copy under $pt\polymc\instances" }
$out = "$pt\results\$Instance-run$Run"
$log = "$out\abort-watch.log"
New-Item -ItemType Directory -Force $out | Out-Null
function Kill-Ours([string]$why) {
    "$(Get-Date -Format o) $why" | Out-File -Append -Encoding utf8 $log
    Get-CimInstance Win32_Process -Filter "Name='java.exe' or Name='javaw.exe'" |
        Where-Object { $_.CommandLine -match [regex]::Escape("$inst\") } |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue; "$(Get-Date -Format o) killed $($_.ProcessId)" | Out-File -Append -Encoding utf8 $log }
}
Add-Type -AssemblyName System.Windows.Forms
$pb = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
"$(Get-Date -Format o) watch start probe=$Probe" | Out-File -Append -Encoding utf8 $log
$end = (Get-Date).AddMinutes($Minutes)
while ((Get-Date) -lt $end) {
    if ((Test-Path "$out\run.log") -and (Select-String -Path "$out\run.log" -Pattern 'launcher exited' -Quiet)) { break }
    $g = "$out\window-guard.log"
    if ((Test-Path $g) -and (Select-String -Path $g -Pattern 'moved|FOREGROUND' -Quiet)) {
        Kill-Ours "ABORT: guard reports a window on the primary monitor or a foreground theft"
        break
    }
    # 'seen' comes before 'moved' (the guard's move can block while the loading window pumps no messages)
    $onPrimary = $false
    if (Test-Path $g) {
        foreach ($m in (Select-String -Path $g -Pattern "seen '.*' at (-?\d+),(-?\d+)")) {
            $x = [int]$m.Matches[0].Groups[1].Value; $y = [int]$m.Matches[0].Groups[2].Value
            if ($x -ge $pb.X -and $x -lt $pb.Right -and $y -ge $pb.Y -and $y -lt $pb.Bottom) { $onPrimary = $true }
        }
    }
    if ($onPrimary) {
        Kill-Ours "ABORT: guard saw a window of ours on the primary monitor"
        break
    }
    $s = "$out\game-stdout.log"
    if ((Test-Path $s) -and (Select-String -Path $s -Pattern 'fcbpack\] window placed and shown' -Quiet) -and
            -not (Select-String -Path $s -Pattern 'fcbpack\] window hints: hidden' -Quiet)) {
        Kill-Ours "ABORT: window created without the hidden/unfocused hints (driver hook not applied)"
        break
    }
    if ((Test-Path $s) -and (Select-String -Path $s -Pattern 'Redirect conflict.*fcbpack|fcbpack.*FAILED' -Quiet)) {
        Kill-Ours "ABORT: the driver window hook was not applied"
        break
    }
    if ($Probe -and (Test-Path $s) -and (Select-String -Path $s -Pattern '\[devtest\] screen net\.minecraft\.client\.gui\.screens\.TitleScreen' -Quiet)) {
        Start-Sleep -Seconds 5
        if ((Test-Path $g) -and (Select-String -Path $g -Pattern 'moved|FOREGROUND' -Quiet)) { Kill-Ours "ABORT: guard event at the title screen"; break }
        Kill-Ours "PROBE OK: title screen reached, no guard event; ending the probe"
        break
    }
    Start-Sleep -Milliseconds 500
}
"$(Get-Date -Format o) watch end" | Out-File -Append -Encoding utf8 $log
