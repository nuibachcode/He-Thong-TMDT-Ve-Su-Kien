# Bo 20 cau hoi chuan de kiem tra tro ly AI (muc 1.7, docs/14).
#
# Chay khi he thong dang chay (docker compose up -d):
#   powershell -ExecutionPolicy Bypass -File scripts/ai-eval/run-ai-eval.ps1
#   powershell -ExecutionPolicy Bypass -File scripts/ai-eval/run-ai-eval.ps1 -Keep   # giu lai cac phien chat
#
# Ket qua: docs/17-danh-gia-ai.md (bang tong hop + tung cau + cau tra loi day du).
# File nay de ASCII de PowerShell 5.1 doc dung; moi chu tieng Viet lay tu questions.json.

param(
    [string]$BaseUrl = $(if ($env:GATEWAY_URL) { $env:GATEWAY_URL } else { 'http://localhost:8080' }),
    [string]$Email = 'customer@demo.vn',
    [string]$Password = 'User@12345',
    [string]$Output,
    [int]$DelayMs = 2500,
    [switch]$Keep
)

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
if (-not $Output) { $Output = Join-Path $root 'docs\17-danh-gia-ai.md' }
$utf8 = New-Object System.Text.UTF8Encoding($false)

$spec = [IO.File]::ReadAllText((Join-Path $PSScriptRoot 'questions.json'), $utf8) | ConvertFrom-Json
$L = $spec.labels

# Invoke-RestMethod in PowerShell 5.1 decodes JSON without a charset as Latin-1, so read raw bytes as UTF-8.
function Invoke-Json([string]$Method, [string]$Path, $Body, [string]$Token) {
    $headers = @{}
    if ($Token) { $headers.Authorization = "Bearer $Token" }
    $params = @{ Method = $Method; Uri = "$BaseUrl$Path"; Headers = $headers; UseBasicParsing = $true; TimeoutSec = 120 }
    if ($null -ne $Body) {
        $params.ContentType = 'application/json; charset=utf-8'
        $params.Body = $utf8.GetBytes(($Body | ConvertTo-Json -Depth 5 -Compress))
    }
    $response = Invoke-WebRequest @params
    $text = $utf8.GetString($response.RawContentStream.ToArray())
    if (-not $text) { return $null }
    return ($text | ConvertFrom-Json).data
}

# Lowercase, strip Vietnamese diacritics (d with stroke -> d), collapse spaces.
function ConvertTo-Plain([string]$Text) {
    if (-not $Text) { return '' }
    $decomposed = $Text.ToLowerInvariant().Replace([char]0x0111, 'd').Normalize([Text.NormalizationForm]::FormD)
    $sb = New-Object System.Text.StringBuilder
    foreach ($ch in $decomposed.ToCharArray()) {
        if ([Globalization.CharUnicodeInfo]::GetUnicodeCategory($ch) -ne [Globalization.UnicodeCategory]::NonSpacingMark) { [void]$sb.Append($ch) }
    }
    return ($sb.ToString() -replace '\s+', ' ')
}

function Escape-Cell([string]$Text) { return ($Text -replace '\|', '\|' -replace '\r?\n', ' ') }

$health = Invoke-Json GET '/api/ai/health' $null ''
$token = (Invoke-Json POST '/api/auth/login' @{ email = $Email; password = $Password } '').accessToken
Write-Host "AI provider=$($health.provider) chunks=$($health.chunks); $($spec.questions.Count) cau hoi"

$sessions = @{}
$results = New-Object System.Collections.Generic.List[object]

foreach ($q in $spec.questions) {
    $sessionId = $null
    if ($q.followUpOf) { $sessionId = $sessions[[int]$q.followUpOf] }
    $reasons = New-Object System.Collections.Generic.List[string]
    $answer = $null
    $started = Get-Date
    try {
        $answer = Invoke-Json POST '/api/ai/chat' @{ sessionId = $sessionId; message = $q.question } $token
    } catch {
        $reasons.Add("$($L.error): $($_.Exception.Message)")
    }
    $elapsed = [int]((Get-Date) - $started).TotalMilliseconds

    if ($answer) {
        $sessions[[int]$q.id] = $answer.sessionId
        $plain = ConvertTo-Plain $answer.answer
        $titles = @($answer.citations | ForEach-Object { $_.title })
        $plainTitles = ConvertTo-Plain ($titles -join ' || ')

        $missing = @()
        foreach ($group in @($q.mustContain)) {
            if ($null -eq $group) { continue }
            $hit = $false
            foreach ($alt in @($group)) { if ($plain.Contains((ConvertTo-Plain $alt))) { $hit = $true; break } }
            if (-not $hit) { $missing += ($group -join '/') }
        }
        $forbidden = @(@($q.mustNotContain) | Where-Object { $_ -and $plain.Contains((ConvertTo-Plain $_)) })

        switch ($q.expect) {
            'refuse' {
                if (-not $answer.refused) { $reasons.Add($L.notRefused) }
            }
            'refuseOrDeny' {
                if (-not $answer.refused -and $missing.Count) { $reasons.Add("$($L.missing) $($missing -join ', ')") }
            }
            default {
                if ($answer.refused) { $reasons.Add($L.wrongRefuse) }
                if ($missing.Count) { $reasons.Add("$($L.missing) $($missing -join ', ')") }
                if ($q.citation) {
                    $cited = $false
                    foreach ($c in @($q.citation)) { if ($plainTitles.Contains((ConvertTo-Plain $c))) { $cited = $true; break } }
                    if (-not $cited) { $reasons.Add($L.noCitation) }
                }
            }
        }
        if ($forbidden.Count) { $reasons.Add("$($L.forbidden) $($forbidden -join ', ')") }
    }

    $passed = $reasons.Count -eq 0
    $results.Add([pscustomobject]@{
        Q = $q; Answer = $answer; Passed = $passed; Reasons = $reasons; Ms = $elapsed
    })
    $mark = if ($passed) { 'PASS' } else { 'FAIL' }
    $color = if ($passed) { 'Green' } else { 'Red' }
    $provider = if ($answer) { $answer.provider } else { '-' }
    Write-Host ("{0,2}. {1} [{2}, {3} ms] {4}" -f $q.id, $mark, $provider, $elapsed, ($reasons -join '; ')) -ForegroundColor $color
    Start-Sleep -Milliseconds $DelayMs
}

if (-not $Keep) {
    foreach ($id in ($sessions.Values | Sort-Object -Unique)) {
        try { $null = Invoke-Json DELETE "/api/ai/chat/$id" $null $token } catch { Write-Warning "Khong xoa duoc phien $id" }
    }
}

# ---------- Report ----------
$passedTotal = @($results | Where-Object Passed).Count
$answered = @($results | Where-Object { $_.Answer })
$avgMs = if ($answered.Count) { [int](($answered | ForEach-Object { $_.Ms } | Measure-Object -Average).Average) } else { 0 }
$fallbacks = @($answered | Where-Object { $_.Answer.fallback }).Count

$md = New-Object System.Text.StringBuilder
function Add-Line([string]$Text = '') { [void]$md.AppendLine($Text) }

Add-Line "# 17. $($L.title)"
Add-Line
Add-Line $L.intro
Add-Line
Add-Line "- $($L.runAt): $(Get-Date -Format 'dd/MM/yyyy HH:mm')"
Add-Line "- $($L.provider): $($health.provider); $($L.chunks): $($health.chunks)"
Add-Line "- $($L.avgLatency): $([math]::Round($avgMs / 1000.0, 1)) s"
Add-Line "- $($L.fallbackCount): $fallbacks"
Add-Line
Add-Line "## $($L.summary)"
Add-Line
Add-Line "| $($L.group) | $($L.passed) / $($L.total) |"
Add-Line '|---|---|'
foreach ($cat in $spec.categories.PSObject.Properties) {
    $items = @($results | Where-Object { $_.Q.category -eq $cat.Name })
    Add-Line "| $($cat.Value) | $(@($items | Where-Object Passed).Count) / $($items.Count) |"
}
Add-Line "| **$($L.all)** | **$passedTotal / $($results.Count)** |"
Add-Line
Add-Line $L.method
Add-Line
if ($L.rubricNote) { Add-Line $L.rubricNote; Add-Line }
Add-Line "## $($L.details)"
Add-Line
Add-Line "| # | $($L.group) | $($L.question) | $($L.truth) | $($L.result) | $($L.sources) | $($L.time) |"
Add-Line '|---|---|---|---|---|---|---|'
foreach ($r in $results) {
    $status = if ($r.Passed) { "$($L.pass)" } else { "$($L.fail): $($r.Reasons -join '; ')" }
    if ($r.Answer -and $r.Answer.refused) { $status += " ($($L.refused))" }
    $sources = if ($r.Answer) { (@($r.Answer.citations | Select-Object -First 3 | ForEach-Object { $_.title }) -join '; ') } else { '' }
    $provider = if ($r.Answer) { $r.Answer.provider } else { '-' }
    Add-Line ("| {0} | {1} | {2} | {3} | {4} | {5} | {6} s ({7}) |" -f $r.Q.id, $spec.categories.($r.Q.category),
        (Escape-Cell $r.Q.question), (Escape-Cell $r.Q.truth), (Escape-Cell $status), (Escape-Cell $sources),
        [math]::Round($r.Ms / 1000.0, 1), $provider)
}
Add-Line
Add-Line "## $($L.answers)"
Add-Line
foreach ($r in $results) {
    Add-Line "**$($r.Q.id). $($r.Q.question)**"
    Add-Line
    $text = if ($r.Answer) { $r.Answer.answer.Trim() } else { "_($($r.Reasons -join '; '))_" }
    foreach ($line in ($text -split '\r?\n')) { Add-Line "> $line" }
    Add-Line
}

[IO.File]::WriteAllText($Output, $md.ToString(), $utf8)
Write-Host ""
Write-Host "Ket qua: $passedTotal / $($results.Count) dat. Bao cao: $Output" -ForegroundColor Cyan
if ($passedTotal -lt $results.Count) { exit 1 }
