<#
  Chay performance test bang JMeter (khong giao dien) va tao bao cao HTML.

  Vi du:
    .\run-test.ps1 -Target backend -Mode load
    .\run-test.ps1 -Target backend -Mode stress
    .\run-test.ps1 -Target ai -Mode load -Threads 4 -Duration 60

  Target : backend (02) | ai (03) | e2e (04)
  Mode   : load | stress | spike | soak
  Ket qua: <OutDir>\<target>-<mode>-t<threads>-<thoi gian>.jtl  va  thu muc ...-report\index.html
#>
param(
    [Parameter(Mandatory = $true)][ValidateSet('backend', 'ai', 'e2e')][string]$Target,
    [ValidateSet('load', 'stress', 'spike', 'soak')][string]$Mode = 'load',
    [int]$Threads = 0,      # >0: chi chay dung muc nay thay cho bang mac dinh
    [int]$Duration = 0,     # >0: ghi de thoi gian chay (giay)
    [string]$OutDir = ''
)
$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not $OutDir) { $OutDir = Join-Path $here 'results' }
New-Item -ItemType Directory -Force $OutDir | Out-Null

# ---- tim JMeter
$jmeter = $null
$cmd = Get-Command jmeter -ErrorAction SilentlyContinue | Select-Object -First 1
if ($cmd) { $jmeter = $cmd.Source }
if (-not $jmeter -and $env:JMETER_HOME) { $jmeter = Join-Path $env:JMETER_HOME 'bin\jmeter.bat' }
if (-not $jmeter) { $jmeter = 'D:\Download\apache-jmeter-5.6.3\apache-jmeter-5.6.3\bin\jmeter.bat' }
if (-not (Test-Path $jmeter)) { throw "Khong tim thay JMeter. Dat bien JMETER_HOME hoac them jmeter vao PATH." }

# ---- kich ban va muc tai
$plans = @{ backend = '02-backend-load.jmx'; ai = '03-ai-service.jmx'; e2e = '04-analysis-e2e.jmx' }
$levels = @{
    backend = @{ load = @(20); stress = @(20, 50, 100, 200); spike = @(100); soak = @(20) }
    ai      = @{ load = @(2);  stress = @(2, 4, 8, 16);       spike = @(16);  soak = @(2) }
    e2e     = @{ load = @(2);  stress = @(2, 4, 8, 16);       spike = @(16);  soak = @(2) }
}
$durations = @{ load = 120; stress = 90; spike = 60; soak = 1200 }
$ramps     = @{ load = 20;  stress = 20; spike = 5;  soak = 20 }

$list = $levels[$Target][$Mode]
if ($Threads -gt 0) { $list = @($Threads) }
$dur = $durations[$Mode]
if ($Duration -gt 0) { $dur = $Duration }
$ramp = $ramps[$Mode]
if ($ramp -gt $dur) { $ramp = [Math]::Max(1, [int]($dur / 3)) }

# ---- kiem tra he thong dang chay
function Test-Url([string]$url) {
    try { Invoke-RestMethod -Uri $url -TimeoutSec 8 | Out-Null; return $true } catch { return $false }
}
$urls = @()
if ($Target -eq 'backend') { $urls = @('http://localhost:8080/api/health') }
if ($Target -eq 'ai')      { $urls = @('http://127.0.0.1:8000/health') }
if ($Target -eq 'e2e')     { $urls = @('http://localhost:8080/api/health', 'http://localhost:8080/api/health/ai') }
foreach ($u in $urls) {
    if (-not (Test-Url $u)) { throw "Khong goi duoc $u - hay khoi dong dich vu truoc (xem huong dan setup)." }
}

# ---- khoi dong nong model AI de lan goi dau khong lam lech ket qua
if ($Target -ne 'backend') {
    $warmUrl = if ($Target -eq 'ai') { 'http://127.0.0.1:8000/predict' } else { 'http://localhost:8080/api/analysis/predict' }
    $bytes = [Text.Encoding]::UTF8.GetBytes('{"text":"Khoi dong nong mo hinh"}')
    for ($i = 0; $i -lt 3; $i++) {
        try { Invoke-RestMethod -Uri $warmUrl -Method Post -ContentType 'application/json; charset=utf-8' -Body $bytes -TimeoutSec 60 | Out-Null } catch { }
    }
}

$env:JVM_ARGS = '-Xms512m -Xmx2g'
$plan = Join-Path $here $plans[$Target]
Write-Host "== $Target / $Mode : muc tai = $($list -join ', ') threads, moi muc $dur giay (ramp-up $ramp giay)"

for ($i = 0; $i -lt $list.Count; $i++) {
    $t = $list[$i]
    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    $name = "$Target-$Mode-t$t-$stamp"
    $jtl = Join-Path $OutDir "$name.jtl"
    $report = Join-Path $OutDir "$name-report"
    Write-Host ""
    Write-Host ">> Chay $t threads ... ($name)"
    # Dung Start-Process: JMeter in canh bao ra stderr, PowerShell 5.1 se coi do la loi neu goi truc tiep.
    # WorkingDirectory = OutDir de file jmeter.log nam trong thu muc ket qua, khong nam trong repo.
    $argLine = '-n -t "{0}" -l "{1}" -e -o "{2}" -Jthreads={3} -Jrampup={4} -Jduration={5}' -f $plan, $jtl, $report, $t, $ramp, $dur
    $proc = Start-Process -FilePath $jmeter -ArgumentList $argLine -WorkingDirectory $OutDir -NoNewWindow -Wait -PassThru
    if ($proc.ExitCode -ne 0) { Write-Warning "JMeter tra ve ma loi $($proc.ExitCode)" }
    Write-Host "   Bao cao: $report\index.html"
    if ($i -lt $list.Count - 1) {
        Write-Host "   Nghi 20 giay de he thong ha nhiet..."
        Start-Sleep -Seconds 20
    }
}
Write-Host ""
Write-Host "Xong. Mo file index.html trong thu muc bao cao de xem."
