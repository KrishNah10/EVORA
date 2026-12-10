# Tests the V9 PROPOSAL on a throwaway PostgreSQL 17 container. Nothing else is touched:
# the container has a random name, listens only on 127.0.0.1, uses a throwaway password,
# and is removed at the end (--rm + docker stop), whatever the outcome.
#
# Usage (Windows PowerShell 5.1, Docker running), from the repository root:
#   powershell -ExecutionPolicy Bypass -File docs\phase5\migrations\Test-V9-OnDisposableDb.ps1
# Exit code 0 = every check passed.

# Continue, not Stop: in PowerShell 5.1 a native command's stderr would otherwise abort the script, and the
# constraint checks below deliberately capture psql errors.
$ErrorActionPreference = 'Continue'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..\..\..')).Path
$migrations = Join-Path $repo 'backend\src\main\resources\db\migration'
$proposal = Join-Path $PSScriptRoot 'V9__reminders_and_notification_preferences.PROPOSED.sql'
$name = 'evora-v9-proposal-' + [guid]::NewGuid().ToString('N').Substring(0, 8)
$pw = [guid]::NewGuid().ToString('N')
$script:failures = 0

function Invoke-Psql([string]$sql) {
    $out = & docker exec $name psql -X -A -t -v ON_ERROR_STOP=1 -U evora_app -d evora_v9 -c $sql 2>&1
    return @{ ok = ($LASTEXITCODE -eq 0); out = (($out | ForEach-Object { "$_" }) -join "`n").Trim() }
}

function Invoke-File([string]$path) {
    & docker cp $path "${name}:/tmp/m.sql" | Out-Null
    $out = & docker exec $name psql -X -q -v ON_ERROR_STOP=1 -U evora_app -d evora_v9 -f /tmp/m.sql 2>&1
    return @{ ok = ($LASTEXITCODE -eq 0); out = (($out | ForEach-Object { "$_" }) -join "`n").Trim() }
}

function Check([string]$label, [bool]$ok, [string]$detail = '') {
    if ($ok) { Write-Output "PASS $label" } else { $script:failures++; Write-Output "FAIL $label :: $detail" }
}

function Expect-Rejected([string]$label, [string]$sql, [string]$constraint) {
    $r = Invoke-Psql $sql
    Check $label ((-not $r.ok) -and $r.out -match [regex]::Escape($constraint)) $r.out
}

try {
    & docker run -d --rm --name $name -p '127.0.0.1::5432' -e POSTGRES_DB=evora_v9 -e POSTGRES_USER=evora_app `
        -e "POSTGRES_PASSWORD=$pw" postgres:17-alpine | Out-Null
    $ready = $false
    for ($i = 0; $i -lt 60 -and -not $ready; $i++) {
        Start-Sleep -Seconds 1
        # The image runs a temporary server for initialisation and restarts it; wait for the real one.
        $initDone = [bool](& docker logs $name 2>&1 | Select-String -SimpleMatch 'PostgreSQL init process complete')
        & docker exec $name pg_isready -U evora_app -d evora_v9 2>$null | Out-Null
        $ready = $initDone -and ($LASTEXITCODE -eq 0) -and (Invoke-Psql 'SELECT 1').ok
    }
    Check 'disposable PostgreSQL 17 container is ready' $ready
    Write-Output ('Server: ' + (Invoke-Psql 'SHOW server_version').out)

    # 1. The current schema, exactly as Flyway would build it (V1..V8 in order).
    foreach ($file in (Get-ChildItem $migrations -Filter 'V*.sql' | Sort-Object { [int]($_.Name -replace '^V(\d+)__.*$', '$1') })) {
        $r = Invoke-File $file.FullName
        Check "applies $($file.Name)" $r.ok $r.out
    }

    # 2. Pre-existing data, so the proposal is tested against a populated V8 database.
    $u1 = [guid]::NewGuid(); $u2 = [guid]::NewGuid(); $v1 = [guid]::NewGuid(); $v2 = [guid]::NewGuid(); $j1 = [guid]::NewGuid()
    $spec = (Invoke-Psql 'SELECT id FROM evora.vehicle_battery_specs ORDER BY id LIMIT 1').out
    $seed = Invoke-Psql ("INSERT INTO evora.user_profiles (id, display_name) VALUES ('$u1', 'Pre-V9 user'), ('$u2', 'Other user');" +
        "INSERT INTO evora.vehicles (id, user_id, battery_spec_id, nickname) VALUES ('$v1', '$u1', '$spec', 'Pre-V9 EV'), ('$v2', '$u2', '$spec', 'Other EV');" +
        "INSERT INTO evora.journeys (id, user_id, vehicle_id, origin_name, origin_latitude, origin_longitude, destination_name, destination_latitude, destination_longitude, initial_soc_pct, initial_soc_source, target_arrival_soc_pct) " +
        "VALUES ('$j1', '$u1', '$v1', 'A', 12.9, 77.5, 'B', 12.3, 76.6, 90, 'MANUAL', 20)")
    Check 'seeds pre-V9 data (2 users, 2 vehicles, 1 journey) through the V8 triggers' $seed.ok $seed.out
    $feedBefore = (Invoke-Psql 'SELECT count(*) FROM evora.sync_change_log').out
    $profilesBefore = (Invoke-Psql 'SELECT md5(string_agg(id::text || sync_version || change_seq, '','' ORDER BY id)) FROM evora.user_profiles').out

    # 3. The proposal.
    $r = Invoke-File $proposal
    Check 'applies V9 proposal on the populated V8 database' $r.ok $r.out

    # 4. Additive only: existing rows and the feed are untouched; new columns have safe defaults.
    Check 'existing sync feed rows unchanged by V9' ((Invoke-Psql 'SELECT count(*) FROM evora.sync_change_log').out -eq $feedBefore)
    Check 'existing profiles unchanged (ids, versions, change_seq)' ((Invoke-Psql 'SELECT md5(string_agg(id::text || sync_version || change_seq, '','' ORDER BY id)) FROM evora.user_profiles').out -eq $profilesBefore)
    $prefs = (Invoke-Psql "SELECT reminders_enabled || ',' || coalesce(low_battery_alert_pct::text, 'null') || ',' || coalesce(quiet_hours_start::text, 'null') FROM evora.user_profiles WHERE id = '$u1'").out
    Check 'existing profile gets reminders_enabled=true, no alert threshold, no quiet hours' ($prefs -eq 'true,null,null') $prefs
    $vehicles = (Invoke-Psql 'SELECT count(*) FROM evora.vehicles').out
    Check 'no rows deleted (2 vehicles remain)' ($vehicles -eq '2') $vehicles

    # 5. Reminders join the per-user sync feed through the V8 trigger functions.
    $rid = [guid]::NewGuid()
    $r = Invoke-Psql "INSERT INTO evora.reminders (id, user_id, vehicle_id, reminder_type, title, due_at) VALUES ('$rid', '$u1', '$v1', 'CHARGE_BY', 'Charge before the trip', now() + interval '1 day')"
    Check 'inserts a reminder' $r.ok $r.out
    $log = (Invoke-Psql "SELECT operation || ':' || change_seq FROM evora.sync_change_log WHERE entity_type = 'REMINDER' AND entity_id = '$rid'").out
    $last = (Invoke-Psql "SELECT last_change_seq FROM evora.user_sync_state WHERE user_id = '$u1'").out
    Check 'reminder insert appears in the feed as UPSERT at the user''s next change_seq' ($log -eq "UPSERT:$last") "$log vs last $last"
    $r = Invoke-Psql "UPDATE evora.reminders SET deleted_at = now(), sync_version = sync_version + 1 WHERE id = '$rid'"
    $tomb = (Invoke-Psql "SELECT count(*) FROM evora.sync_change_log WHERE entity_type = 'REMINDER' AND entity_id = '$rid' AND operation = 'DELETE' AND deleted").out
    Check 'soft delete of a reminder appears as a DELETE tombstone' ($r.ok -and $tomb -eq '1') "$($r.out) $tomb"
    $seqs = (Invoke-Psql "SELECT bool_and(change_seq = rn) FROM (SELECT change_seq, row_number() OVER (ORDER BY change_seq) rn FROM evora.sync_change_log WHERE user_id = '$u1') s").out
    Check 'user feed stays gap-free from 1 after V9 writes' ($seqs -eq 't') $seqs

    # 6. Constraints.
    Expect-Rejected 'unknown reminder type rejected' "INSERT INTO evora.reminders (id, user_id, reminder_type, title, due_at) VALUES (gen_random_uuid(), '$u1', 'PUSH_SPAM', 'x', now())" 'ck_reminders_type'
    Expect-Rejected 'COMPLETED without completed_at rejected' "INSERT INTO evora.reminders (id, user_id, reminder_type, title, due_at, reminder_status) VALUES (gen_random_uuid(), '$u1', 'CUSTOM', 'x', now(), 'COMPLETED')" 'ck_reminders_completed_at'
    Expect-Rejected 'journey link only on JOURNEY_DEPARTURE' "INSERT INTO evora.reminders (id, user_id, journey_id, reminder_type, title, due_at) VALUES (gen_random_uuid(), '$u1', '$j1', 'CUSTOM', 'x', now())" 'ck_reminders_journey_type'
    Expect-Rejected 'another user''s vehicle rejected by the composite foreign key' "INSERT INTO evora.reminders (id, user_id, vehicle_id, reminder_type, title, due_at) VALUES (gen_random_uuid(), '$u1', '$v2', 'SERVICE_DUE', 'x', now())" 'fk_reminders_user_vehicle'
    Expect-Rejected 'blank title rejected' "INSERT INTO evora.reminders (id, user_id, reminder_type, title, due_at) VALUES (gen_random_uuid(), '$u1', 'CUSTOM', '   ', now())" 'ck_reminders_title'
    Expect-Rejected 'repeat interval above 366 days rejected' "INSERT INTO evora.reminders (id, user_id, reminder_type, title, due_at, repeat_every_days) VALUES (gen_random_uuid(), '$u1', 'CUSTOM', 'x', now(), 400)" 'ck_reminders_repeat'
    Expect-Rejected 'low-battery threshold outside 5-50 rejected' "UPDATE evora.user_profiles SET low_battery_alert_pct = 80 WHERE id = '$u1'" 'ck_user_profiles_low_battery_alert'
    Expect-Rejected 'quiet hours must have both ends' "UPDATE evora.user_profiles SET quiet_hours_start = '22:00' WHERE id = '$u1'" 'ck_user_profiles_quiet_hours'
    Expect-Rejected 'feed still rejects unknown entity types' "INSERT INTO evora.sync_change_log (user_id, change_seq, entity_type, entity_id, operation) VALUES ('$u1', 999, 'NOTIFICATION', gen_random_uuid(), 'UPSERT')" 'ck_sync_change_log_entity_type'
    $r = Invoke-Psql "INSERT INTO evora.reminders (id, user_id, journey_id, reminder_type, title, due_at, repeat_every_days) VALUES (gen_random_uuid(), '$u1', '$j1', 'JOURNEY_DEPARTURE', 'Leave at 6', now(), 7)"
    Check 'valid JOURNEY_DEPARTURE reminder with a weekly repeat accepted' $r.ok $r.out

    # 7. Account deletion (profile delete) cascades to reminders without feed side effects.
    $r = Invoke-Psql "DELETE FROM evora.user_profiles WHERE id = '$u1'"
    $left = (Invoke-Psql "SELECT (SELECT count(*) FROM evora.reminders WHERE user_id = '$u1') || ',' || (SELECT count(*) FROM evora.sync_change_log WHERE user_id = '$u1')").out
    Check 'account deletion removes the user''s reminders and feed rows' ($r.ok -and $left -eq '0,0') "$($r.out) $left"
    $other = (Invoke-Psql "SELECT count(*) FROM evora.vehicles WHERE user_id = '$u2'").out
    Check 'other user''s data untouched by that deletion' ($other -eq '1') $other
}
finally {
    & docker stop $name 2>$null | Out-Null
    $gone = -not (& docker ps -a --format '{{.Names}}' | Select-String -SimpleMatch $name)
    Check 'disposable container removed' $gone
    Write-Output "FAILURES $script:failures"
}
if ($script:failures -gt 0) { exit 1 } else { exit 0 }
