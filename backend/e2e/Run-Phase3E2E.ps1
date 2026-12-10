# Live end-to-end run (Phase 3 API + Phase 4 sync contract + Phase 5 checks): throwaway PostgreSQL 17 + Keycloak 26.8.2 (committed realm) + the built API jar.
# Never touches evora-postgres-dev, backend/.env or any named volume. Passwords are random, in memory only.
$ErrorActionPreference = 'Stop'
# Usage (Windows PowerShell 5.1, Docker running, after `mvnw clean verify` built target\backend-0.0.1-SNAPSHOT.jar):
#   powershell -ExecutionPolicy Bypass -File backend\e2e\Run-Phase3E2E.ps1
# Needs python 3 on PATH. Logs go to %TEMP%\evora-e2e.
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$repo = Split-Path -Parent $here
$pgName = 'evora-pg-e2e'; $kcName = 'evora-kc-e2e'
$pgPort = 55433; $kcPort = 8092; $apiPort = 18081
$kcBase = "http://localhost:$kcPort"; $apiBase = "http://localhost:$apiPort"
$logDir = Join-Path $env:TEMP 'evora-e2e'; New-Item -ItemType Directory -Force $logDir | Out-Null
$apiLog = Join-Path $logDir 'api.log'
$app = $null
function Invoke-Sql([string] $sql) {
    $out = & docker exec $pgName psql -X -A -t -v ON_ERROR_STOP=1 -U evora_app -d evora_e2e -c $sql
    if ($LASTEXITCODE -ne 0) { throw "psql failed: $sql" }
    return ($out | Out-String).Trim()
}
try {
    $bytes = New-Object byte[] 24; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $pgPw = [Convert]::ToBase64String($bytes).Replace('+', 'x').Replace('/', 'y').Replace('=', '')
    & docker run -d --rm --name $pgName -p "127.0.0.1:${pgPort}:5432" -e POSTGRES_DB=evora_e2e -e POSTGRES_USER=evora_app `
        -e "POSTGRES_PASSWORD=$pgPw" postgres:17-alpine | Out-Null
    & docker run -d --rm --name $kcName -p "127.0.0.1:${kcPort}:8080" -e "KC_HOSTNAME=$kcBase" -e KC_HEALTH_ENABLED=true `
        -v "$repo\keycloak:/opt/keycloak/data/import:ro" quay.io/keycloak/keycloak:26.8.2 start-dev --import-realm | Out-Null
    'CONTAINERS_STARTED'

    $ready = $false
    for ($i = 0; $i -lt 120; $i++) {
        try { Invoke-RestMethod "$kcBase/realms/evora/.well-known/openid-configuration" | Out-Null; $ready = $true; break } catch { Start-Sleep 2 }
    }
    if (-not $ready) { throw 'Keycloak not ready' }
    'KEYCLOAK_READY'

    $env:DB_HOST = 'localhost'; $env:DB_PORT = "$pgPort"; $env:DB_NAME = 'evora_e2e'; $env:DB_USERNAME = 'evora_app'; $env:DB_PASSWORD = $pgPw
    $env:EVORA_JWT_ISSUER = "$kcBase/realms/evora"; $env:EVORA_JWT_JWKS_URI = "$kcBase/realms/evora/protocol/openid-connect/certs"
    $env:SERVER_PORT = "$apiPort"
    $java = "$env:USERPROFILE\.jdks\jdk-25.0.5.1+2\bin\java.exe"
    $app = Start-Process -FilePath $java -ArgumentList @('-jar', "`"$repo\target\backend-0.0.1-SNAPSHOT.jar`"", '--spring.profiles.active=dev') `
        -RedirectStandardOutput $apiLog -RedirectStandardError "$apiLog.err" -PassThru -WindowStyle Hidden
    foreach ($n in 'DB_HOST','DB_PORT','DB_NAME','DB_USERNAME','DB_PASSWORD','EVORA_JWT_ISSUER','EVORA_JWT_JWKS_URI','SERVER_PORT') { Remove-Item "Env:$n" }
    $pgPw = $null

    $ready = $false
    for ($i = 0; $i -lt 90; $i++) {
        try { if ((Invoke-RestMethod "$apiBase/actuator/health").status -eq 'UP') { $ready = $true; break } } catch { Start-Sleep 2 }
    }
    if (-not $ready) { Get-Content $apiLog -Tail 30; throw 'API not ready' }
    'API_READY'

    # Test-only catalog rows (the real catalogs are empty until curated data / a station feed exists).
    $specId = [guid]::NewGuid(); $stationId = [guid]::NewGuid(); $connectorId = [guid]::NewGuid()
    Invoke-Sql ("INSERT INTO evora.vehicle_battery_specs (id, make, model, vehicle_category, nominal_capacity_kwh, usable_capacity_kwh, baseline_efficiency_wh_per_km, primary_connector_type, is_verified_catalog) " +
        "VALUES ('$specId', 'E2E-TEST-ONLY', 'Not a real vehicle', 'FOUR_WHEELER', 40, 36, 140, 'CCS2', true)") | Out-Null
    Invoke-Sql ("INSERT INTO evora.charging_stations (id, name, latitude, longitude) VALUES ('$stationId', 'E2E-TEST-ONLY station', 12.971599, 77.594566);" +
        "INSERT INTO evora.charging_connectors (id, station_id, connector_code, connector_type, power_type, max_power_kw) VALUES ('$connectorId', '$stationId', '1', 'CCS2', 'DC', 60)") | Out-Null
    'SEEDED'

    $py = & python -I -B "$here\phase3_e2e.py" $kcBase $apiBase $specId $stationId $connectorId
    $pyExit = $LASTEXITCODE
    $py | Where-Object { $_ -notmatch '^\{' }
    "E2E_CLIENT_EXIT=$pyExit"
    'ACCOUNT DELETION (D2):'
    & cmd /c "python -I -B `"$here\account_deletion_e2e.py`" $kcBase $apiBase $specId $stationId $connectorId 2>&1"
    "DELETION_CLIENT_EXIT=$LASTEXITCODE"
    'DB tombstones: ' + (Invoke-Sql "SELECT count(*) FROM evora.deleted_accounts")
    'DB catalogue rows (V7): ' + (Invoke-Sql "SELECT count(*) FROM evora.vehicle_battery_specs WHERE make IN ('Tata Motors','Mahindra') AND is_verified_catalog")
    $ids = $py | Where-Object { $_ -match '^\{' } | Select-Object -First 1 | ConvertFrom-Json

    # Database-side evidence.
    'DB: ' + (Invoke-Sql "SELECT version() ")
    'DB flyway: ' + (Invoke-Sql "SELECT string_agg(version || ':' || success, ',' ORDER BY installed_rank) FROM evora.flyway_schema_history WHERE version IS NOT NULL")
    if ($ids) {
        'DB live session: ' + (Invoke-Sql "SELECT session_status || ' sync=' || sync_version || ' deleted=' || (deleted_at IS NOT NULL) FROM evora.charging_sessions WHERE id = '$($ids.session)'")
        'DB deleted session tombstone kept: ' + (Invoke-Sql "SELECT 'deleted=' || (deleted_at IS NOT NULL) || ' sync=' || sync_version FROM evora.charging_sessions WHERE id = '$($ids.logged)'")
        'DB readings of user (no duplicates after retry): ' + (Invoke-Sql "SELECT count(*) || ' rows, ' || count(DISTINCT id) || ' distinct' FROM evora.battery_consumption_records WHERE user_id = '$($ids.user)'")
        'DB soft-deleted vehicle kept as tombstone: ' + (Invoke-Sql "SELECT count(*) FROM evora.vehicles WHERE user_id = '$($ids.user)' AND deleted_at IS NOT NULL")
        'DB profile rows for the two users: ' + (Invoke-Sql "SELECT count(*) FROM evora.user_profiles")
    }
    'DB password-like columns in evora schema (excluding the V8 create_payload_hash idempotency fingerprints): ' + (Invoke-Sql "SELECT count(*) FROM information_schema.columns WHERE table_schema = 'evora' AND column_name ~* '(pass|hash|secret)' AND column_name <> 'create_payload_hash'")
    'DB create_payload_hash idempotency fingerprint columns (V8, SHA-256 of request payloads): ' + (Invoke-Sql "SELECT count(*) FROM information_schema.columns WHERE table_schema = 'evora' AND column_name = 'create_payload_hash'")
    'API log lines mentioning Bearer/password: ' + ((Select-String -Path $apiLog, "$apiLog.err" -Pattern 'Bearer ey|password=' -SimpleMatch:$false | Measure-Object).Count)
    'API log ERROR lines: ' + ((Select-String -Path $apiLog -Pattern ' ERROR ' -CaseSensitive | Measure-Object).Count)
}
finally {
    if ($app -and -not $app.HasExited) { Stop-Process -Id $app.Id -Force }
    & docker stop $kcName $pgName 2>$null | Out-Null
    'CLEANED_UP'
}
