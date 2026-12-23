# Cap nhat tu dong (CD) cho TicketGo.
#
# Chay trong thu muc demo (ban clone nhanh main, co file .env):
#   powershell -ExecutionPolicy Bypass -File scripts/deploy.ps1            # keo code moi + cap nhat
#   powershell -ExecutionPolicy Bypass -File scripts/deploy.ps1 -Smoke     # them smoke test sau khi cap nhat
#   powershell -ExecutionPolicy Bypass -File scripts/deploy.ps1 -NoPull -Services order,catalog   # cap nhat tay
#
# Cach lam:
#   1. Doc commit da deploy lan truoc (.deploy/last-deployed).
#   2. git pull --ff-only de lay commit moi nhat cua nhanh main.
#   3. So sanh 2 commit, chi build lai service co file thay doi
#      (services/order/** -> order, frontend/** -> frontend, ...).
#   4. docker compose up -d --build --no-deps <service>: chi container do tat/bat lai,
#      cac service khac van phuc vu binh thuong.
#   5. Cho healthcheck "healthy", ghi lich su vao .deploy/history.log.
# Phien ban (APP_VERSION) = ma commit ngan, hien o Grafana va footer website.

param(
    [string[]]$Services,
    [switch]$NoPull,
    [switch]$Smoke,
    [string]$Branch = 'main',
    [int]$TimeoutSec = 300
)

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$stateDir = Join-Path $root '.deploy'
$lastFile = Join-Path $stateDir 'last-deployed'
$historyFile = Join-Path $stateDir 'history.log'
New-Item -ItemType Directory -Force $stateDir | Out-Null

function Write-Step([string]$text) { Write-Host "==> $text" -ForegroundColor Cyan }

function Invoke-Git {
    $output = & git @args
    if ($LASTEXITCODE -ne 0) { throw "git $($args -join ' ') that bai" }
    return $output
}

# Thu muc -> ten service trong docker-compose.yml
$serviceDirs = [ordered]@{
    'services/identity/'  = 'identity'
    'services/catalog/'   = 'catalog'
    'services/inventory/' = 'inventory'
    'services/order/'     = 'order'
    'services/payment/'   = 'payment'
    'services/ai/'        = 'ai-service'
    'services/gateway/'   = 'gateway'
    'frontend/'           = 'frontend'
}
$allApps = @($serviceDirs.Values)

$previous = if (Test-Path $lastFile) { (Get-Content $lastFile -Raw).Trim() } else { '' }

if (-not $NoPull) {
    $current = (Invoke-Git rev-parse --abbrev-ref HEAD).Trim()
    if ($current -ne $Branch) { throw "Thu muc deploy dang o nhanh '$current', can o nhanh '$Branch'." }
    if (Invoke-Git status --porcelain --untracked-files=no) {
        Write-Warning 'Thu muc deploy co file da sua chua commit; chung se duoc build cung.'
    }
    Write-Step "Lay code moi tu origin/$Branch"
    Invoke-Git pull --ff-only origin $Branch | Out-Host
}

$head = (Invoke-Git rev-parse HEAD).Trim()
$version = (Invoke-Git rev-parse --short HEAD).Trim()

$apps = New-Object System.Collections.Generic.List[string]
$restartMonitoring = $false
$recreateAll = $false

if ($Services) {
    # "-Services order,catalog" arrives as one string when run with -File: split it here.
    foreach ($item in $Services) {
        foreach ($name in ($item -split ',')) {
            $name = $name.Trim()
            if (-not $name) { continue }
            if ($allApps -notcontains $name) { throw "Khong co service '$name'. Chon trong: $($allApps -join ', ')" }
            if (-not $apps.Contains($name)) { $apps.Add($name) }
        }
    }
} elseif (-not $previous) {
    Write-Step 'Chua co lan deploy nao truoc do: cap nhat toan bo'
    $recreateAll = $true
} elseif ($previous -eq $head) {
    Write-Host "Khong co commit moi (dang chay $version). Khong can cap nhat."
    exit 0
} else {
    $changed = @(Invoke-Git diff --name-only $previous $head)
    Write-Step "$($changed.Count) file thay doi tu $($previous.Substring(0, 7)) den $version"
    $changed | Select-Object -First 15 | ForEach-Object { Write-Host "    $_" }
    if ($changed.Count -gt 15) { Write-Host "    ... va $($changed.Count - 15) file khac" }
    foreach ($file in $changed) {
        if ($file -eq 'docker-compose.yml' -or $file.StartsWith('infra/postgres/')) { $recreateAll = $true }
        elseif ($file.StartsWith('infra/monitoring/')) { $restartMonitoring = $true }
        else {
            foreach ($dir in $serviceDirs.Keys) {
                if ($file.StartsWith($dir) -and -not $apps.Contains($serviceDirs[$dir])) { $apps.Add($serviceDirs[$dir]) }
            }
        }
    }
}

$env:APP_VERSION = $version
$started = Get-Date

if ($recreateAll) {
    Write-Step "Build va khoi dong lai toan bo he thong (APP_VERSION=$version)"
    & docker compose up -d --build
    if ($LASTEXITCODE -ne 0) { throw 'docker compose up that bai' }
    $apps = New-Object System.Collections.Generic.List[string]
    foreach ($s in $allApps) { $apps.Add($s) }
} elseif ($apps.Count -gt 0) {
    Write-Step "Build va thay container: $($apps -join ', ') (APP_VERSION=$version)"
    & docker compose up -d --build --no-deps @apps
    if ($LASTEXITCODE -ne 0) { throw 'docker compose up that bai' }
}

if ($restartMonitoring -and -not $recreateAll) {
    Write-Step 'Cau hinh giam sat thay doi: khoi dong lai Prometheus va Grafana'
    & docker compose up -d prometheus grafana
    & docker compose restart prometheus grafana
}

if ($apps.Count -eq 0 -and -not $restartMonitoring -and -not $recreateAll) {
    Write-Host 'Commit moi chi doi tai lieu/script, khong service nao can build lai.'
}

# Cho cac container vua thay tro lai "healthy"
foreach ($app in $apps) {
    $name = "ticketgo-$app"
    Write-Host -NoNewline "    cho $name "
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    while ($true) {
        $state = (& docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' $name 2>$null)
        if ($state -eq 'healthy' -or $state -eq 'running') { Write-Host " $state" -ForegroundColor Green; break }
        if ((Get-Date) -gt $deadline) {
            Write-Host " $state" -ForegroundColor Red
            & docker compose logs --tail 40 $app
            Add-Content $historyFile "$(Get-Date -Format s) FAILED $version $($apps -join ',')"
            throw "$name khong healthy sau $TimeoutSec giay. Sua loi roi push commit moi (hoac git revert) de cap nhat lai."
        }
        Write-Host -NoNewline '.'
        Start-Sleep -Seconds 3
    }
}

if ($Smoke) {
    Write-Step 'Smoke test'
    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'smoke.ps1')
    if ($LASTEXITCODE -ne 0) { throw 'Smoke test that bai' }
}

Set-Content -Path $lastFile -Value $head -Encoding ascii
$seconds = [int]((Get-Date) - $started).TotalSeconds
$list = if ($apps.Count) { $apps -join ',' } else { '-' }
Add-Content $historyFile "$(Get-Date -Format s) OK $version $list ${seconds}s"
Write-Step "Xong: phien ban $version dang chay ($list, $seconds giay)"
