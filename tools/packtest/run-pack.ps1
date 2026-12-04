# One unattended pack-test login without any launcher UI: starts the window guard, starts the game
# through driver/launch.py (javaw directly, no console), waits for it to quit by itself (the pack
# driver stops it; launch.py kills it after the timeout) and collects logs, dumps and screenshots.
# Usage: powershell -File run-pack.ps1 -Instance atm10aa -Run 1 [-TimeoutMinutes 60]
param(
    [Parameter(Mandatory)] [string]$Instance,
    [Parameter(Mandatory)] [string]$Run,
    [int]$TimeoutMinutes = 60
)
$pt = (Resolve-Path $(if ($env:FCB_PACKTEST) { $env:FCB_PACKTEST } else { "$PSScriptRoot\..\..\packtest" })).Path
# the instance copy, resolved: everything below (the cleanup of leftover processes included) only touches this path
$inst = (Resolve-Path "$pt\polymc\instances\$Instance" -ErrorAction Stop).Path
if (-not $inst.StartsWith("$pt\polymc\instances\", [StringComparison]::OrdinalIgnoreCase)) { throw "$inst is not an instance copy under $pt\polymc\instances" }
$out = "$pt\results\$Instance-run$Run"
New-Item -ItemType Directory -Force $out | Out-Null
Remove-Item -Force -ErrorAction SilentlyContinue "$inst\minecraft\fcb-devtest.log", "$pt\window-guard.stop"
$shots = "$inst\minecraft\screenshots"
$before = if (Test-Path $shots) { @(Get-ChildItem $shots -Name) } else { @() }
$dumpsBefore = @(Get-ChildItem "$inst\minecraft" -Filter 'fcb-pack-dump-*.txt' -Name -ErrorAction SilentlyContinue)
$start = Get-Date

$guard = Start-Process powershell -WindowStyle Hidden -PassThru -ArgumentList @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "$PSScriptRoot\window-guard.ps1", '-Minutes', ($TimeoutMinutes + 10), '-Log', "$out\window-guard.log", '-StopFile', "$pt\window-guard.stop")
Start-Sleep -Seconds 3
"$(Get-Date -Format o) launching $Instance" | Tee-Object -Append "$out\run.log"
$p = Start-Process python -WindowStyle Hidden -PassThru -Wait -RedirectStandardOutput "$out\launch.log" -RedirectStandardError "$out\launch.err" -ArgumentList @('-I', "$PSScriptRoot\launch.py", "`"$inst`"", '--timeout-min', $TimeoutMinutes, '--log', "$out\game-stdout.log")
"$(Get-Date -Format o) launcher exited $($p.ExitCode)" | Tee-Object -Append "$out\run.log"

# leave nothing behind: children of the game (crash helpers) that still run from this instance
Get-CimInstance Win32_Process -Filter "Name='java.exe' or Name='javaw.exe'" | Where-Object { $_.CommandLine -match [regex]::Escape("$inst\") } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue; "killed leftover $($_.ProcessId)" | Tee-Object -Append "$out\run.log" }
New-Item -ItemType File -Force "$pt\window-guard.stop" | Out-Null
Start-Sleep -Seconds 2
Stop-Process -Id $guard.Id -Force -ErrorAction SilentlyContinue

Copy-Item -ErrorAction SilentlyContinue "$inst\minecraft\logs\latest.log", "$inst\minecraft\logs\debug.log", "$inst\minecraft\logs\fastcraftbook-debug.log", "$inst\minecraft\fcb-devtest.log", "$inst\launch-cmd.txt" $out
Get-ChildItem -ErrorAction SilentlyContinue "$inst\minecraft\crash-reports" | Where-Object { $_.LastWriteTime -gt $start } | Copy-Item -Destination $out
Get-ChildItem -ErrorAction SilentlyContinue "$inst\minecraft" -Filter 'fcb-pack-dump-*.txt' | Where-Object { $dumpsBefore -notcontains $_.Name } | Copy-Item -Destination $out
if (Test-Path $shots) { Get-ChildItem $shots | Where-Object { $_.LastWriteTime -gt $start } | Copy-Item -Destination $out }
"$(Get-Date -Format o) done" | Tee-Object -Append "$out\run.log"
