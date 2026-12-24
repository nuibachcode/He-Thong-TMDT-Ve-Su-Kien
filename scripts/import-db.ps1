# Khoi phuc CSDL TicketGo tu thu muc do export-db.ps1 tao ra.
#   docker compose up -d postgres mongo
#   powershell -ExecutionPolicy Bypass -File scripts/import-db.ps1 [-From database]
#   docker compose up -d
# Ban dump co lenh DROP ... IF EXISTS nen chay lai nhieu lan van duoc.
param([string]$From = "database", [string]$Pg = "ticketgo-postgres", [string]$Mongo = "ticketgo-mongo")

$ErrorActionPreference = "Stop"
$pgUser = if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { "tmdt" }

foreach ($file in Get-ChildItem "$From/postgres/*.sql") {
    $db = $file.BaseName
    docker exec $Pg psql -U $pgUser -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='$db'" | Set-Variable exists
    if (-not $exists) { docker exec $Pg createdb -U $pgUser $db }
    if ($db -eq "ai_db") { docker exec $Pg psql -q -U $pgUser -d ai_db -c "CREATE EXTENSION IF NOT EXISTS vector" }
    docker cp $file.FullName "${Pg}:/tmp/$db.sql" | Out-Null
    docker exec $Pg psql -q -v ON_ERROR_STOP=1 -U $pgUser -d $db -f "/tmp/$db.sql" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Khoi phuc $db that bai" }
    docker exec $Pg rm "/tmp/$db.sql"
    Write-Host "PostgreSQL ${db}: da khoi phuc"
}

foreach ($file in Get-ChildItem "$From/mongo/*.archive.gz") {
    docker cp $file.FullName "${Mongo}:/tmp/$($file.Name)" | Out-Null
    docker exec $Mongo mongorestore --quiet --drop --gzip --archive="/tmp/$($file.Name)"
    if ($LASTEXITCODE -ne 0) { throw "Khoi phuc $($file.Name) that bai" }
    docker exec $Mongo rm "/tmp/$($file.Name)"
    Write-Host "MongoDB $($file.Name): da khoi phuc"
}
Write-Host "Xong. Chay 'docker compose up -d' de bat cac service."
