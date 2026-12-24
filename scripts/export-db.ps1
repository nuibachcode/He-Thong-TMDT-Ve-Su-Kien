# Xuat toan bo CSDL cua TicketGo (5 database PostgreSQL + 2 database MongoDB).
#   powershell -ExecutionPolicy Bypass -File scripts/export-db.ps1 [-Out database]
# Chay khi he thong dang chay (docker compose up -d). Khong can dung service.
param([string]$Out = "database")

$ErrorActionPreference = "Stop"
$pgUser = if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { "tmdt" }
$pgDbs = @("identity_db", "inventory_db", "order_db", "payment_db", "ai_db")
$mongoDbs = @("catalog", "ai")

New-Item -ItemType Directory -Force "$Out/postgres", "$Out/mongo", "$Out/mongo-json" | Out-Null

# Dump trong container roi docker cp ra ngoai: khong dung redirect cua PowerShell
# vi Windows PowerShell 5.1 ghi file thanh UTF-16 lam hong dump.
foreach ($db in $pgDbs) {
    docker exec ticketgo-postgres pg_dump -U $pgUser -d $db --clean --if-exists --no-owner --no-privileges -f "/tmp/$db.sql"
    if ($LASTEXITCODE -ne 0) { throw "pg_dump $db that bai" }
    docker cp "ticketgo-postgres:/tmp/$db.sql" "$Out/postgres/$db.sql" | Out-Null
    docker exec ticketgo-postgres rm "/tmp/$db.sql"
    Write-Host "PostgreSQL $db -> $Out/postgres/$db.sql"
}

foreach ($db in $mongoDbs) {
    docker exec ticketgo-mongo mongodump --quiet --db $db --gzip --archive="/tmp/$db.archive.gz"
    if ($LASTEXITCODE -ne 0) { throw "mongodump $db that bai" }
    docker cp "ticketgo-mongo:/tmp/$db.archive.gz" "$Out/mongo/$db.archive.gz" | Out-Null
    docker exec ticketgo-mongo rm "/tmp/$db.archive.gz"
    # Ban JSON de doc bang mat (moi collection mot file)
    $cols = docker exec ticketgo-mongo mongosh --quiet $db --eval "db.getCollectionNames().join('\n')"
    New-Item -ItemType Directory -Force "$Out/mongo-json/$db" | Out-Null
    foreach ($col in ($cols -split "`n" | Where-Object { $_.Trim() })) {
        $col = $col.Trim()
        docker exec ticketgo-mongo mongoexport --quiet --db $db --collection $col --jsonArray --pretty --out "/tmp/$col.json"
        docker cp "ticketgo-mongo:/tmp/$col.json" "$Out/mongo-json/$db/$col.json" | Out-Null
        docker exec ticketgo-mongo rm "/tmp/$col.json"
    }
    Write-Host "MongoDB $db -> $Out/mongo/$db.archive.gz (+ JSON)"
}
Write-Host "Xong. Khoi phuc: powershell -ExecutionPolicy Bypass -File scripts/import-db.ps1 -From $Out"
