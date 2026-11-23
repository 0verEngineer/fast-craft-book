# Keeps every window of packtest processes (PolyMC copy, the game) off the primary monitor and
# logs whether one of them ever became the foreground window. Run in the background while a
# pack test runs; stops after -Minutes or when the stop file exists.
param(
    [int]$Minutes = 120,
    [string]$Log = "$(if ($env:FCB_PACKTEST) { $env:FCB_PACKTEST } else { "$PSScriptRoot\..\..\packtest" })\window-guard.log",
    [string]$StopFile = "$(if ($env:FCB_PACKTEST) { $env:FCB_PACKTEST } else { "$PSScriptRoot\..\..\packtest" })\window-guard.stop"
)
Add-Type -TypeDefinition @"
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
public static class WG {
    public delegate bool EnumProc(IntPtr h, IntPtr p);
    [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc cb, IntPtr p);
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
    [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
    [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr h, IntPtr after, int x, int y, int cx, int cy, uint flags);
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int cmd);
    [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, System.Text.StringBuilder s, int n);
    [StructLayout(LayoutKind.Sequential)] public struct RECT { public int L, T, R, B; }
    public static List<IntPtr> WindowsOf(HashSet<uint> pids) {
        var list = new List<IntPtr>();
        EnumWindows((h, p) => { uint pid; GetWindowThreadProcessId(h, out pid); if (pids.Contains(pid) && IsWindowVisible(h)) list.Add(h); return true; }, IntPtr.Zero);
        return list;
    }
    public static string Title(IntPtr h) { var sb = new System.Text.StringBuilder(256); GetWindowText(h, sb, 256); return sb.ToString(); }
}
"@
Add-Type -AssemblyName System.Windows.Forms
$secondary = [System.Windows.Forms.Screen]::AllScreens | Where-Object { -not $_.Primary } | Select-Object -First 1
$pb = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
if ($null -eq $secondary) {
    # no secondary monitor (switched off): keep windows off the desktop, like DevTest's BackgroundWindow does,
    # and give the foreground back at once if one of ours takes it (minimize, then re-show without activation)
    $offDesktop = $true
    $vs = [System.Windows.Forms.SystemInformation]::VirtualScreen
    $tx = $vs.Right + 200; $ty = $vs.Bottom + 200
    "$(Get-Date -Format o) no secondary monitor: off-desktop mode" | Out-File -Append $Log
} else {
    $offDesktop = $false
    $tx = $secondary.Bounds.X + 60; $ty = $secondary.Bounds.Y + 80
}
"$(Get-Date -Format o) guard start, target $tx,$ty" | Out-File -Append $Log
$end = (Get-Date).AddMinutes($Minutes)
$pids = New-Object 'System.Collections.Generic.HashSet[uint32]'
$lastRefresh = [DateTime]::MinValue
$lastFg = [IntPtr]::Zero
$seen = New-Object 'System.Collections.Generic.HashSet[int64]'
while ((Get-Date) -lt $end -and -not (Test-Path $StopFile)) {
    if (((Get-Date) - $lastRefresh).TotalMilliseconds -gt 700) {
        $pids.Clear()
        $procs = @(Get-CimInstance Win32_Process -Filter "Name='polymc.exe' or Name='java.exe' or Name='javaw.exe'")
        $procs | Where-Object { $_.CommandLine -match 'packtest' } | ForEach-Object { [void]$pids.Add([uint32]$_.ProcessId) }
        # the game rewrites its own command line (Sodium): also take children of tracked processes
        for ($k = 0; $k -lt 3; $k++) {
            $procs | Where-Object { $pids.Contains([uint32]$_.ParentProcessId) } | ForEach-Object { [void]$pids.Add([uint32]$_.ProcessId) }
        }
        $lastRefresh = Get-Date
    }
    if ($pids.Count -gt 0) {
        foreach ($h in [WG]::WindowsOf($pids)) {
            $r = New-Object WG+RECT
            [void][WG]::GetWindowRect($h, [ref]$r)
            $cx = ($r.L + $r.R) / 2; $cy = ($r.T + $r.B) / 2
            if ($seen.Add([int64]$h)) { "$(Get-Date -Format o) seen '$([WG]::Title($h))' at $($r.L),$($r.T)" | Out-File -Append $Log }
            if ($cx -ge $pb.X -and $cx -lt $pb.Right -and $cy -ge $pb.Y -and $cy -lt $pb.Bottom) {
                # SWP_NOSIZE|SWP_NOZORDER|SWP_NOACTIVATE|SWP_ASYNCWINDOWPOS (never block on a window that pumps no messages)
                [void][WG]::SetWindowPos($h, [IntPtr]::Zero, $tx, $ty, 0, 0, 0x0001 -bor 0x0004 -bor 0x0010 -bor 0x4000)
                "$(Get-Date -Format o) moved '$([WG]::Title($h))' from $($r.L),$($r.T)" | Out-File -Append $Log
            }
        }
        $fg = [WG]::GetForegroundWindow()
        if ($fg -ne $lastFg) {
            $lastFg = $fg
            [uint32]$fpid = 0
            [void][WG]::GetWindowThreadProcessId($fg, [ref]$fpid)
            if ($pids.Contains($fpid)) {
                "$(Get-Date -Format o) FOREGROUND taken by '$([WG]::Title($fg))' pid $fpid" | Out-File -Append $Log
                if ($offDesktop) {
                    [void][WG]::ShowWindow($fg, 6)   # SW_MINIMIZE: activates the next window
                    Start-Sleep -Milliseconds 300
                    [void][WG]::ShowWindow($fg, 4)   # SW_SHOWNOACTIVATE
                    [void][WG]::SetWindowPos($fg, [IntPtr]::Zero, $tx, $ty, 0, 0, 0x0001 -bor 0x0004 -bor 0x0010 -bor 0x4000)
                    $now = [WG]::GetForegroundWindow(); [uint32]$npid = 0; [void][WG]::GetWindowThreadProcessId($now, [ref]$npid)
                    "$(Get-Date -Format o) foreground given back (minimize/show), now pid $npid ours=$($pids.Contains($npid))" | Out-File -Append $Log
                    $lastFg = $now
                }
            }
        }
    }
    Start-Sleep -Milliseconds 25
}
"$(Get-Date -Format o) guard end" | Out-File -Append $Log

