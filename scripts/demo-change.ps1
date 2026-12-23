# Kich ban cap nhat da thiet ke san cho buoi demo (docs/16-kich-ban-cap-nhat.md).
#
# Yeu cau nghiep vu: "Khach chuyen khoan khong kip trong 10 phut -> tang thoi gian giu cho len 15 phut".
# Script sua dung 4 file, cham 3 service:
#   - order      : BookingService.HOLD_MINUTES 10 -> 15 (luat nghiep vu that, het han don)
#   - frontend   : chu "giu cho 10 phut" tren trang su kien va trang chu
#   - ai-service : chinh sach trong kho tri thuc RAG (tro ly AI tra loi theo luat moi)
# 5 service con lai (identity, catalog, inventory, payment, gateway) khong bi khoi dong lai.
#
# Chay o thu muc lam viec (KHONG phai thu muc demo):
#   powershell -ExecutionPolicy Bypass -File scripts/demo-change.ps1          # 10 -> 15 phut
#   powershell -ExecutionPolicy Bypass -File scripts/demo-change.ps1 -Revert  # 15 -> 10 phut
# Sau do: git commit -am "feat: giu cho 15 phut" ; git push origin main

param([switch]$Revert)

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$root = Split-Path -Parent $PSScriptRoot

# File nay de ASCII de PowerShell 5.1 doc dung: chu co dau viet bang ma \uXXXX cua regex .NET.
# "phut" = ph\u00FAt. Bo qua "bat dau 15 phut" (gio dong soat ve) trong chinh sach check-in.
$from, $to = if ($Revert) { 15, 10 } else { 10, 15 }
$minutes = "(?<!b\u1EAFt \u0111\u1EA7u )\b$from (?=ph\u00FAt)"

$edits = @(
    @{ Path = 'services/order/src/main/java/vn/edu/tmdt/order/service/BookingService.java'
       Pattern = "HOLD_MINUTES = $from;"; Replacement = "HOLD_MINUTES = $to;" },
    @{ Path = 'frontend/src/pages/EventDetail.tsx'; Pattern = $minutes; Replacement = "$to " },
    @{ Path = 'frontend/src/pages/Home.tsx'; Pattern = $minutes; Replacement = "$to " },
    @{ Path = 'services/ai/src/main/resources/seed/policies.json'; Pattern = $minutes; Replacement = "$to " }
)

$utf8 = New-Object System.Text.UTF8Encoding($false)
$changed = 0
foreach ($edit in $edits) {
    $file = Join-Path $root $edit.Path
    $text = [IO.File]::ReadAllText($file, $utf8)
    $count = ([regex]::Matches($text, $edit.Pattern)).Count
    if ($count -eq 0) {
        Write-Host "  (bo qua) $($edit.Path): da la $to phut" -ForegroundColor Yellow
        continue
    }
    [IO.File]::WriteAllText($file, [regex]::Replace($text, $edit.Pattern, $edit.Replacement), $utf8)
    Write-Host "  da sua $($edit.Path): $count cho" -ForegroundColor Green
    $changed++
}

if ($changed -eq 0) {
    Write-Host "Khong co gi de sua: thoi gian giu cho da la $to phut."
    exit 0
}

Write-Host ""
Write-Host "Thoi gian giu cho: $from -> $to phut. Cac file thay doi:"
& git -C $root diff --stat -- $($edits | ForEach-Object { $_.Path })
Write-Host ""
Write-Host "Buoc tiep theo:"
Write-Host "  git commit -am `"feat: giu cho $to phut cho khach kip thanh toan`""
Write-Host "  git push origin main"
