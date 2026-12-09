"""Live end-to-end check: real Keycloak browser flows -> real EVORA API -> throwaway PostgreSQL 17.

Covers the Phase 3 API plus the Phase 4 contract (expectedSyncVersion optimistic concurrency, client-id
idempotent creates, waypoint schema v1, the per-user sync feed) and the Phase 5 vehicle archive rules.
Every block runs even if an earlier one failed; a missing prerequisite is reported as a FAIL, never skipped
silently. Exit code 1 when any check fails.

Registration and login go through Keycloak's own HTML forms (authorization code + PKCE, exactly what the
mobile app will use); no admin API and no password grant. Passwords are random and never printed.
Usage: python -I phase3_e2e.py <keycloak_base> <api_base> <spec_id> <station_id> <connector_id>
"""
import base64
import hashlib
import html
import http.cookiejar
import json
import os
import re
import secrets
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid
from datetime import datetime, timedelta, timezone

KC, API, SPEC_ID, STATION_ID, CONNECTOR_ID = sys.argv[1:6]
REALM = KC + "/realms/evora/protocol/openid-connect"
REDIRECT = "evora://oauth/callback"  # the only app redirect the Phase 4 realm allows
RESULTS = []


def check(name, ok, detail=""):
    RESULTS.append(("PASS" if ok else "FAIL", name, detail))


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def browser():
    # Keycloak 26 marks its login cookies Secure; browsers still send them to http://localhost (a secure
    # context), so the jar must too.
    policy = http.cookiejar.DefaultCookiePolicy(secure_protocols=("https", "wss", "http"))
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar(policy)), NoRedirect())


def call(opener, url, data=None, headers=None, method=None):
    body = None
    if isinstance(data, dict):
        body = urllib.parse.urlencode(data).encode()
    elif isinstance(data, (bytes, str)):
        body = data.encode() if isinstance(data, str) else data
    req = urllib.request.Request(url, data=body, headers=headers or {}, method=method)
    try:
        with opener.open(req, timeout=30) as r:
            return r.status, dict(r.headers), r.read().decode()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read().decode()


def follow(opener, url, data=None):
    """Follows http(s) redirects; stops at the app's evora:// redirect."""
    status, headers, body = call(opener, url, data)
    while status in (301, 302, 303) and headers.get("Location", "").startswith("http"):
        status, headers, body = call(opener, urllib.parse.urljoin(url, headers["Location"]))
    return status, headers, body


def form_action(page, form_id):
    for tag in re.findall(r"<form[^>]*>", page):
        if f'id="{form_id}"' in tag:
            return html.unescape(re.search(r'action="([^"]+)"', tag).group(1))
    return None


def pkce():
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    return verifier, challenge


def auth_query(challenge, state):
    return urllib.parse.urlencode({"client_id": "evora-mobile", "redirect_uri": REDIRECT, "response_type": "code",
                                   "scope": "openid", "code_challenge": challenge, "code_challenge_method": "S256",
                                   "state": state})


def code_from(headers, state):
    location = headers.get("Location", "")
    if not location.startswith(REDIRECT):
        return None
    query = urllib.parse.parse_qs(urllib.parse.urlparse(location).query)
    return query["code"][0] if query.get("state", [None])[0] == state else None


def exchange(code, verifier):
    status, _, body = call(browser(), REALM + "/token", {"grant_type": "authorization_code", "code": code,
                                                        "redirect_uri": REDIRECT, "client_id": "evora-mobile",
                                                        "code_verifier": verifier})
    return status, json.loads(body)


def claims(jwt):
    def part(p):
        return json.loads(base64.urlsafe_b64decode(p + "=" * (-len(p) % 4)))
    head, payload, _ = jwt.split(".")
    return part(head), part(payload)


def register(email, password):
    """Registers through the hosted form; returns tokens or None."""
    verifier, challenge = pkce()
    state = secrets.token_urlsafe(12)
    b = browser()
    status, _, page = follow(b, REALM + "/registrations?" + auth_query(challenge, state))
    action = form_action(page, "kc-register-form")
    if status != 200 or not action:
        return None, f"no registration form (status {status})"
    fields = {"email": email, "firstName": "Asha", "lastName": "Rao", "password": password, "password-confirm": password}
    status, headers, page = call(b, action, fields)
    code = code_from(headers, state)
    if not code:
        error = re.search(r'(?s)class="[^"]*(?:kc-feedback-text|pf-m-error|input-error)[^"]*"[^>]*>(.*?)<', page)
        return None, "rejected: " + (html.unescape(error.group(1)).strip() if error else f"status {status}")
    status, tokens = exchange(code, verifier)
    return (tokens if status == 200 else None), f"token status {status}"


def login(email, password):
    verifier, challenge = pkce()
    state = secrets.token_urlsafe(12)
    b = browser()
    status, _, page = follow(b, REALM + "/auth?" + auth_query(challenge, state))
    action = form_action(page, "kc-form-login")
    status, headers, page = call(b, action, {"username": email, "password": password, "credentialId": ""})
    code = code_from(headers, state)
    if not code:
        return None, "invalid" if "Invalid username or password" in page else f"status {status}"
    status, tokens = exchange(code, verifier)
    return (tokens if status == 200 else None), f"token status {status}"


def api(token, method, path, payload=None):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = None
    if payload is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(payload)
    status, h, body = call(urllib.request.build_opener(), API + path, data, headers, method)
    try:
        parsed = json.loads(body) if body else None
    except ValueError:
        parsed = body
    return status, parsed, h


def iso(dt):
    return dt.astimezone(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")


CTX = {}


def block(name, fn):
    """Runs one block of checks; an exception is recorded as a failure instead of aborting later blocks."""
    try:
        fn()
    except Exception as exc:  # noqa: BLE001 - the harness must report, not crash
        check(f"[{name}] block ran to completion", False, f"{type(exc).__name__}: {exc}")


def need(*keys):
    missing = [k for k in keys if CTX.get(k) is None]
    if missing:
        raise RuntimeError("prerequisite missing (an earlier block failed): " + ", ".join(missing))
    return [CTX[k] for k in keys]


def field_of(body):
    try:
        return body["errors"][0]["field"]
    except (TypeError, KeyError, IndexError):
        return None


def title_of(body):
    return body.get("title") if isinstance(body, dict) else None


def identity():
    alice, bob = f"asha.{uuid.uuid4().hex[:8]}@example.test", f"ravi.{uuid.uuid4().hex[:8]}@example.test"
    alice_pw, bob_pw = secrets.token_urlsafe(18), secrets.token_urlsafe(18)
    tokens, detail = register(f"weak.{uuid.uuid4().hex[:8]}@example.test", "short1")
    check("registration rejects a password below the 12-character policy", tokens is None, detail)
    tokens, detail = register(alice, alice_pw)
    check("registration through the hosted form issues tokens (code + PKCE)", tokens is not None, detail)
    if not tokens:
        return
    head, access = claims(tokens["access_token"])
    check("access token: RS256, aud contains evora-api, UUID sub, 300 s lifetime",
          head["alg"] == "RS256" and "evora-api" in (access["aud"] if isinstance(access["aud"], list) else [access["aud"]])
          and re.fullmatch(r"[0-9a-f-]{36}", access["sub"]) is not None and access["exp"] - access["iat"] == 300,
          f"alg={head['alg']} aud={access['aud']} lifetime={access['exp'] - access['iat']}s")
    dup, detail = register(alice, secrets.token_urlsafe(18))
    check("registering an existing email is refused", dup is None, detail)
    bad, detail = login(alice, "wrong-" + secrets.token_urlsafe(10))
    check("login with a wrong password is refused", bad is None and detail == "invalid", detail)
    good, detail = login(alice, alice_pw)
    check("login with the right password issues tokens", good is not None, detail)
    if good:
        CTX["good"], CTX["token"] = good, good["access_token"]
        CTX["alice"], CTX["alice_pw"] = alice, alice_pw  # in memory only, never printed
    bob_tokens, detail = register(bob, bob_pw)
    check("second user registers", bob_tokens is not None, detail)
    if bob_tokens:
        CTX["bob_token"] = bob_tokens["access_token"]


def api_auth():
    token, good = need("token", "good")
    status, _, h = api(None, "GET", "/api/v1/me")
    check("no token -> 401 with WWW-Authenticate: Bearer", status == 401 and h.get("WWW-Authenticate", "").startswith("Bearer"), str(status))
    tampered = token[:-4] + ("AAAA" if not token.endswith("AAAA") else "BBBB")
    check("tampered token -> 401", api(tampered, "GET", "/api/v1/me")[0] == 401)
    check("ID token is not accepted as an access token", api(good["id_token"], "GET", "/api/v1/me")[0] == 401)


def profile():
    (token,) = need("token")
    status, me, _ = api(token, "GET", "/api/v1/me")
    check("GET /me provisions the profile; id is the token sub", status == 200 and me["id"] == claims(token)[1]["sub"], f"{status}")
    check("profile exposes no credential fields", not any(k for k in me if re.search("pass|hash|secret|token", k, re.I)), ",".join(me))
    version = me["syncVersion"]
    status, me, _ = api(token, "PATCH", "/api/v1/me", {"expectedSyncVersion": version, "displayName": "Asha R"})
    check("PATCH /me updates the display name and bumps syncVersion", status == 200 and me["displayName"] == "Asha R" and me["syncVersion"] == version + 1, str(status))
    status, body, _ = api(token, "PATCH", "/api/v1/me", {"expectedSyncVersion": me["syncVersion"], "displayName": "x" * 500})
    check("PATCH /me validates input (400 on displayName)", status == 400 and field_of(body) == "displayName", f"{status} {field_of(body)}")
    status, body, _ = api(token, "PATCH", "/api/v1/me", {"displayName": "No version"})
    check("PATCH /me without expectedSyncVersion -> 400", status == 400 and field_of(body) == "expectedSyncVersion", f"{status} {field_of(body)}")
    status, body, _ = api(token, "PATCH", "/api/v1/me", {"expectedSyncVersion": version, "displayName": "Stale"})
    check("PATCH /me with a stale expectedSyncVersion -> 409 with the current record",
          status == 409 and title_of(body) == "Sync version conflict" and body["currentSyncVersion"] == version + 1
          and body["record"]["displayName"] == "Asha R", f"{status} {title_of(body)}")


def vehicles():
    (token,) = need("token")
    status, specs, _ = api(token, "GET", "/api/v1/battery-specs")
    check("battery-spec catalog lists the test-only spec", status == 200 and any(s["id"] == SPEC_ID for s in specs), f"{len(specs)} specs")
    client_id = str(uuid.uuid4())
    body = {"id": client_id, "batterySpecId": SPEC_ID, "nickname": "Nexon", "registrationNumber": "KA01AB1234"}
    status, vehicle, h = api(token, "POST", "/api/v1/vehicles", body)
    check("create vehicle with a client id -> 201 + Location, first vehicle is default",
          status == 201 and vehicle["id"] == client_id and vehicle["defaultVehicle"] and h.get("Location", "").endswith(client_id), str(status))
    CTX["vid"] = vid = vehicle["id"]
    status, replay, h = api(token, "POST", "/api/v1/vehicles", body)
    check("replaying the same create -> 200 + Idempotent-Replay, same record",
          status == 200 and h.get("Idempotent-Replay") == "true" and replay["id"] == client_id, f"{status} {h.get('Idempotent-Replay')}")
    status, body409, _ = api(token, "POST", "/api/v1/vehicles", dict(body, nickname="Different"))
    check("same client id with a different payload -> 409", status == 409, str(status))
    status, listed, _ = api(token, "GET", "/api/v1/vehicles")
    check("list / get vehicle (exactly one row after the replay)",
          status == 200 and [v["id"] for v in listed] == [vid] and api(token, "GET", f"/api/v1/vehicles/{vid}")[0] == 200, str(len(listed)))
    status, vehicle, _ = api(token, "PATCH", f"/api/v1/vehicles/{vid}", {"expectedSyncVersion": 1, "minReserveSocPct": 15})
    check("update vehicle with expectedSyncVersion", status == 200 and vehicle["minReserveSocPct"] == 15 and vehicle["syncVersion"] == 2, str(status))
    status, body, _ = api(token, "PATCH", f"/api/v1/vehicles/{vid}", {"expectedSyncVersion": 1, "nickname": "Stale"})
    check("stale vehicle update -> 409 Sync version conflict", status == 409 and title_of(body) == "Sync version conflict"
          and body["currentSyncVersion"] == 2, f"{status} {title_of(body)}")
    check("unknown vehicle id -> 404", api(token, "GET", f"/api/v1/vehicles/{uuid.uuid4()}")[0] == 404)
    check("malformed vehicle id -> 400", api(token, "GET", "/api/v1/vehicles/not-a-uuid")[0] == 400)

    # Phase 5 archive rules
    status, spare, _ = api(token, "POST", "/api/v1/vehicles", {"batterySpecId": SPEC_ID, "nickname": "Old car"})
    status, spare, _ = api(token, "PATCH", f"/api/v1/vehicles/{spare['id']}", {"expectedSyncVersion": spare["syncVersion"], "vehicleStatus": "ARCHIVED"})
    check("archive a vehicle -> ARCHIVED and not default", status == 200 and spare["vehicleStatus"] == "ARCHIVED" and not spare["defaultVehicle"], str(status))
    status, body, _ = api(token, "PATCH", f"/api/v1/vehicles/{spare['id']}", {"expectedSyncVersion": spare["syncVersion"], "defaultVehicle": True})
    check("an archived vehicle cannot become the default -> 400 on defaultVehicle", status == 400 and field_of(body) == "defaultVehicle", f"{status} {field_of(body)}")
    active = api(token, "GET", "/api/v1/vehicles?status=ACTIVE")[1]
    archived = api(token, "GET", "/api/v1/vehicles?status=ARCHIVED")[1]
    check("?status filter separates active and archived vehicles",
          [v["id"] for v in active] == [vid] and [v["id"] for v in archived] == [spare["id"]], f"{len(active)}/{len(archived)}")


def stations():
    (token,) = need("token")
    status, found, _ = api(token, "GET", "/api/v1/stations?minLat=12.5&maxLat=13.5&minLon=77&maxLon=78&connectorType=CCS2")
    check("station search finds the test-only station with its connectors",
          status == 200 and [s["id"] for s in found["stations"]] == [STATION_ID] and len(found["stations"][0]["connectors"]) == 1, str(status))
    check("station detail", api(token, "GET", f"/api/v1/stations/{STATION_ID}")[0] == 200)
    check("oversized search box -> 400", api(token, "GET", "/api/v1/stations?minLat=10&maxLat=13&minLon=77&maxLon=78")[0] == 400)
    status, near, _ = api(None, "GET", "/api/v1/stations/nearby?latitude=12.98&longitude=77.60&radiusKm=5")
    hit = near["stations"][0] if status == 200 and near["stations"] else {}
    check("nearby search (public, no token): test station first, straight-line distance about 1.1 km",
          status == 200 and near["distanceBasis"] == "STRAIGHT_LINE" and hit.get("station", {}).get("id") == STATION_ID
          and 0.9 < hit.get("distanceKm", 0) < 1.3, f"{status} {hit.get('distanceKm')}")
    check("nearby radius above 100 km -> 400", api(None, "GET", "/api/v1/stations/nearby?latitude=12.98&longitude=77.60&radiusKm=101")[0] == 400)


def waypoints(*stops):
    points = [{"sequence": i, "type": kind, "latitude": lat, "longitude": lon, "name": name}
              for i, (kind, name, lat, lon) in enumerate(stops)]
    return {"schemaVersion": 1, "waypoints": points}


def journeys():
    token, vid = need("token", "vid")
    status, journey, _ = api(token, "POST", "/api/v1/journeys", {
        "vehicleId": vid, "originName": "Bengaluru", "originLatitude": 12.9716, "originLongitude": 77.5946,
        "destinationName": "Mysuru", "destinationLatitude": 12.2958, "destinationLongitude": 76.6394, "initialSocPct": 92})
    check("create journey (target SoC defaults to vehicle reserve)", status == 201 and journey["targetArrivalSocPct"] == 15, str(status))
    CTX["jid"] = jid = journey["id"]
    route_body = {"routeSource": "ONLINE_PLANNER", "totalDistanceKm": 145.2, "estimatedDurationMinutes": 180,
                  "estimatedEnergyKwh": 21.3, "estimatedArrivalSocPct": 38,
                  "waypointsSummary": waypoints(("ORIGIN", "Bengaluru", 12.9716, 77.5946), ("WAYPOINT", "Mandya", 12.5223, 76.8970),
                                                ("DESTINATION", "Mysuru", 12.2958, 76.6394))}
    status, route, _ = api(token, "POST", f"/api/v1/journeys/{jid}/routes", route_body)
    check("first route (waypoint schema v1) is version 1 and selected", status == 201 and route["routeVersion"] == 1 and route["selected"], str(status))
    CTX["route_id"] = route["id"] if status == 201 else None
    status, body, _ = api(token, "POST", f"/api/v1/journeys/{jid}/routes", dict(route_body, waypointsSummary=[{"name": "Mandya"}]))
    check("legacy (pre-v1) waypoint list -> 400", status == 400, str(status))
    status, route2, _ = api(token, "POST", f"/api/v1/journeys/{jid}/routes", {
        "routeSource": "OFFLINE_CACHE", "totalDistanceKm": 150, "estimatedDurationMinutes": 190,
        "estimatedEnergyKwh": 22, "estimatedArrivalSocPct": 35})
    CTX["route2_id"] = route2["id"] if status == 201 else None
    api(token, "POST", f"/api/v1/journeys/{jid}/routes/{route2['id']}/select")
    status, routes, _ = api(token, "GET", f"/api/v1/journeys/{jid}/routes")
    check("selecting route 2 leaves exactly one selected route", [r["selected"] for r in routes] == [False, True], str([r["selected"] for r in routes]))
    version = api(token, "GET", f"/api/v1/journeys/{jid}")[1]["syncVersion"]
    status, journey, _ = api(token, "PATCH", f"/api/v1/journeys/{jid}", {"expectedSyncVersion": version, "journeyStatus": "ACTIVE"})
    check("journey PLANNED -> ACTIVE stamps the start time", status == 200 and journey["actualStartedAt"], str(status))
    status, body, _ = api(token, "PATCH", f"/api/v1/journeys/{jid}", {"expectedSyncVersion": journey["syncVersion"], "journeyStatus": "PLANNED"})
    check("journey ACTIVE -> PLANNED is refused (400 on journeyStatus)", status == 400 and field_of(body) == "journeyStatus", f"{status} {field_of(body)}")


def sessions():
    token, vid, jid = need("token", "vid", "jid")
    now = datetime.now(timezone.utc)
    status, session, _ = api(token, "POST", "/api/v1/charging-sessions", {
        "vehicleId": vid, "journeyId": jid, "stationId": STATION_ID, "connectorId": CONNECTOR_ID,
        "dataSource": "MANUAL", "sessionStatus": "IN_PROGRESS", "startSocPct": 22})
    check("live session: IN_PROGRESS stamps startedAt", status == 201 and session["startedAt"], str(status))
    CTX["sid"] = sid = session["id"]
    status, body, _ = api(token, "PATCH", f"/api/v1/charging-sessions/{sid}", {"expectedSyncVersion": 1, "sessionStatus": "PLANNED"})
    check("IN_PROGRESS -> PLANNED is refused (400 on sessionStatus)", status == 400 and field_of(body) == "sessionStatus", f"{status} {field_of(body)}")
    status, session, _ = api(token, "PATCH", f"/api/v1/charging-sessions/{sid}", {"expectedSyncVersion": 1, "sessionStatus": "COMPLETED", "endSocPct": 80, "energyDeliveredKwh": 24.4})
    check("IN_PROGRESS -> COMPLETED stamps endedAt", status == 200 and session["endedAt"], str(status))
    status, session, _ = api(token, "PATCH", f"/api/v1/charging-sessions/{sid}", {"expectedSyncVersion": 2, "totalCostInr": 512.4, "dataSource": "CPO_RECEIPT"})
    check("late receipt correction after completion", status == 200 and session["totalCostInr"] == 512.4 and session["syncVersion"] == 3, str(status))
    CTX["sid_version"] = session["syncVersion"] if status == 200 else None
    started = now - timedelta(hours=5)
    status, logged, _ = api(token, "POST", "/api/v1/charging-sessions", {
        "vehicleId": vid, "dataSource": "MANUAL", "sessionStatus": "COMPLETED", "adHocLocationName": "Home wall box",
        "startedAt": iso(started), "endedAt": iso(started + timedelta(hours=2))})
    check("session logged afterwards keeps the phone's times", status == 201 and logged["startedAt"] == iso(started), f"{status} {logged.get('startedAt') if isinstance(logged, dict) else ''}")
    CTX["logged"] = logged["id"]
    check("delete session without expectedSyncVersion -> 400", api(token, "DELETE", f"/api/v1/charging-sessions/{logged['id']}")[0] == 400)
    deleted = api(token, "DELETE", f"/api/v1/charging-sessions/{logged['id']}?expectedSyncVersion={logged['syncVersion']}")[0]
    after = api(token, "GET", f"/api/v1/charging-sessions/{logged['id']}")[0]
    check("delete session -> 204, then 404", deleted == 204 and after == 404, f"{deleted} then {after}")
    status, listed, _ = api(token, "GET", "/api/v1/charging-sessions")
    check("deleted session no longer listed", status == 200 and [s["id"] for s in listed] == [sid], str(len(listed)))


def session_rules():
    """M5: one session in progress per vehicle, SoC never drops while charging, summary totals."""
    token, bob_token, vid = need("token", "bob_token", "vid")
    status, active, _ = api(token, "POST", "/api/v1/charging-sessions", {
        "vehicleId": vid, "dataSource": "TELEMETRY", "sessionStatus": "IN_PROGRESS", "startSocPct": 30})
    check("M5: start a session", status == 201, str(status))
    status, body, _ = api(token, "POST", "/api/v1/charging-sessions", {"vehicleId": vid, "dataSource": "MANUAL", "sessionStatus": "IN_PROGRESS"})
    check("M5: second session in progress on the same vehicle -> 409 active-session-conflict naming the first",
          status == 409 and isinstance(body, dict) and body.get("type", "").endswith("/active-session-conflict")
          and body.get("activeSessionId") == active["id"], f"{status} {body.get('type') if isinstance(body, dict) else body}")
    status, body, _ = api(token, "PATCH", f"/api/v1/charging-sessions/{active['id']}", {"expectedSyncVersion": 1, "endSocPct": 20})
    check("M5: end SoC below start SoC -> 400 on endSocPct", status == 400 and field_of(body) == "endSocPct", f"{status} {field_of(body)}")
    status, done, _ = api(token, "PATCH", f"/api/v1/charging-sessions/{active['id']}", {
        "expectedSyncVersion": 1, "sessionStatus": "COMPLETED", "endSocPct": 75, "energyDeliveredKwh": 18.5, "totalCostInr": 370})
    check("M5: complete the session", status == 200 and done["sessionStatus"] == "COMPLETED", str(status))
    status, summ, _ = api(token, "GET", f"/api/v1/charging-sessions/summary?vehicleId={vid}")
    c = summ.get("completed", {}) if isinstance(summ, dict) else {}
    check("M5: summary counts completed sessions with energy, cost, average and provenance",
          status == 200 and c.get("sessions", 0) >= 2 and c.get("sessionsWithEnergyAndCost", 0) >= 1
          and c.get("averageCostPerKwhInr") is not None and c.get("costProvenance") in ("MEASURED", "USER_ENTERED", "ESTIMATED"),
          f"{status} {c.get('sessions')} {c.get('averageCostPerKwhInr')}")
    status = api(bob_token, "GET", f"/api/v1/charging-sessions/summary?vehicleId={vid}")[0]
    check("M5: another user's vehicle in the summary filter -> 404", status == 404, str(status))


def battery():
    token, vid, jid = need("token", "vid", "jid")
    now = datetime.now(timezone.utc)
    first, second = str(uuid.uuid4()), str(uuid.uuid4())
    CTX["first_reading"] = first
    one = {"id": first, "vehicleId": vid, "journeyId": jid, "recordedAt": iso(now - timedelta(minutes=30)),
           "dataSource": "MANUAL", "socPct": 70, "latitude": 12.5, "longitude": 76.9}
    if CTX.get("route2_id"):
        one["journeyRouteId"] = CTX["route2_id"]
    batch = [one, {"id": second, "vehicleId": vid, "journeyId": jid, "recordedAt": iso(now - timedelta(minutes=10)), "dataSource": "MANUAL", "socPct": 61.5}]
    status, result, _ = api(token, "POST", "/api/v1/battery-records", {"records": batch})
    check("batch upload -> 201, created 2", status == 201 and result["created"] == 2, str(status))
    status, result, _ = api(token, "POST", "/api/v1/battery-records", {"records": batch + [{"vehicleId": vid, "recordedAt": iso(now), "dataSource": "MANUAL", "socPct": 60}]})
    check("retried upload adds only the new reading", status == 201 and result["created"] == 1 and len(result["records"]) == 3, str(status))
    status, page, _ = api(token, "GET", f"/api/v1/battery-records?vehicleId={vid}")
    check("vehicle readings (default 7-day window), oldest first", status == 200 and [r["socPct"] for r in page["records"]] == [70, 61.5, 60], str([r["socPct"] for r in page["records"]]))
    status, page, _ = api(token, "GET", f"/api/v1/battery-records?journeyId={jid}")
    check("journey readings", status == 200 and len(page["records"]) == 2, str(status))
    status, latest, _ = api(token, "GET", f"/api/v1/battery-records/latest?vehicleId={vid}")
    check("latest reading", status == 200 and latest["socPct"] == 60, str(status))
    check("readings cannot be deleted (405)", api(token, "DELETE", f"/api/v1/battery-records/{first}")[0] == 405)
    too_many = [{"vehicleId": vid, "recordedAt": iso(now), "dataSource": "MANUAL", "socPct": 50}] * 501
    check("501 readings -> 400", api(token, "POST", "/api/v1/battery-records", {"records": too_many})[0] == 400)


def insights():
    """M2: read-only battery insights over the readings uploaded by the battery block."""
    token, bob_token, vid = need("token", "bob_token", "vid")
    status, body, _ = api(token, "GET", f"/api/v1/battery-insights?vehicleId={vid}")
    ok = status == 200
    check("insights: manual readings only -> latest USER_ENTERED, SoH null, efficiency unavailable",
          ok and body["latestReading"]["provenance"] == "USER_ENTERED" and body["stateOfHealth"] is None
          and body["window"]["readingsBySource"]["MANUAL"] == 3 and body["window"]["efficiency"]["whPerKm"] is None
          and body["window"]["efficiency"]["unavailableReason"] == "NO_ENERGY_AND_DISTANCE_READINGS"
          and body["spec"]["provenance"] == "CATALOGUE", str(status))
    now = datetime.now(timezone.utc)
    obd = [{"vehicleId": vid, "recordedAt": iso(now - timedelta(minutes=8)), "dataSource": "TELEMETRY_OBD", "socPct": 58,
            "distanceDeltaKm": 12, "energyConsumedKwh": 1.8, "sohPct": 96.4},
           {"vehicleId": vid, "recordedAt": iso(now - timedelta(minutes=4)), "dataSource": "TELEMETRY_OBD", "socPct": 55,
            "distanceDeltaKm": 8, "energyConsumedKwh": 1.2}]
    check("insights: telemetry readings uploaded", api(token, "POST", "/api/v1/battery-records", {"records": obd})[0] == 201)
    status, body, _ = api(token, "GET", f"/api/v1/battery-insights?vehicleId={vid}")
    eff = body["window"]["efficiency"] if status == 200 else {}
    check("insights: 3.0 kWh / 20 km -> 150.0 Wh/km MEASURED, SoH 96.4 MEASURED",
          status == 200 and eff.get("whPerKm") == 150.0 and eff.get("provenance") == "MEASURED"
          and eff.get("contributingReadings") == 2 and body["stateOfHealth"]["sohPct"] == 96.4
          and body["stateOfHealth"]["provenance"] == "MEASURED", f"{status} {eff.get('whPerKm')} {eff.get('provenance')}")
    zone = api(token, "GET", "/api/v1/me")[1]["timezone"]
    status, hist, _ = api(token, "GET", f"/api/v1/battery-insights/history?vehicleId={vid}&bucket=DAY")
    check("insights history: DAY buckets in the profile time zone, all 5 readings counted",
          status == 200 and hist["timezone"] == zone and sum(b["readingCount"] for b in hist["buckets"]) == 5,
          f"{status} {hist.get('timezone') if isinstance(hist, dict) else None}")
    status, body, _ = api(token, "GET", f"/api/v1/battery-insights?vehicleId={vid}&from={iso(now)}&to={iso(now - timedelta(days=1))}")
    check("insights: from after to -> 400 on to", status == 400 and field_of(body) == "to", f"{status} {field_of(body)}")
    statuses = [api(bob_token, "GET", f"/api/v1/battery-insights{p}?vehicleId={vid}")[0] for p in ("", "/history")]
    check("cross-user insights and history of another user's vehicle -> 404", statuses == [404, 404], str(statuses))
    check("insights without a token -> 401", api(None, "GET", f"/api/v1/battery-insights?vehicleId={vid}")[0] == 401)


def estimates():
    """M3: deterministic trip energy estimates, labelled with their basis and limits."""
    token, bob_token, vid = need("token", "bob_token", "vid")
    trip = {"vehicleId": vid, "originLatitude": 13.0827, "originLongitude": 80.2707,
            "destinationLatitude": 11.9416, "destinationLongitude": 79.8083, "initialSocPct": 88}
    status, est, _ = api(token, "POST", "/api/v1/journey-estimates", trip)
    ok = status == 200 and isinstance(est, dict)
    check("estimate without road distance: ESTIMATED, straight line x 1.30, limitations listed",
          ok and est["provenance"] == "ESTIMATED" and est["distance"]["basis"] == "STRAIGHT_LINE_WITH_DETOUR_FACTOR"
          and est["distance"]["straightLineKm"] == 136.452 and "NO_LIVE_TRAFFIC" in est["limitations"]
          and "NO_ROUTE_GEOMETRY" in est["limitations"], str(status))
    status, est, _ = api(token, "POST", "/api/v1/journey-estimates", dict(trip, roadDistanceKm=151.2))
    eff = (est or {}).get("efficiency") or {}
    expected = round(151.2 * eff.get("whPerKm", 0) / 1000, 3)
    check("estimate with road distance: energy = km x Wh/km / 1000, efficiency source labelled",
          status == 200 and est["distance"]["basis"] == "ROAD_DISTANCE_PROVIDED"
          and eff.get("source") in ("CATALOGUE", "OBSERVED") and abs(est["energyKwh"] - expected) < 0.0015,
          f"{status} {eff.get('source')} {est.get('energyKwh') if isinstance(est, dict) else None} vs {expected}")
    status, body, _ = api(token, "POST", "/api/v1/journey-estimates", dict(trip, roadDistanceKm=100))
    check("road distance shorter than the straight line -> 400 on roadDistanceKm",
          status == 400 and field_of(body) == "roadDistanceKm", f"{status} {field_of(body)}")
    status, body, _ = api(bob_token, "POST", "/api/v1/journey-estimates", trip)
    check("estimate for another user's vehicle -> 400 on vehicleId (nothing revealed)",
          status == 400 and field_of(body) == "vehicleId", f"{status} {field_of(body)}")


def openapi():
    """M7: every Phase 5 endpoint is in the served OpenAPI document; optionally export it for the frontend types."""
    (token,) = need("token")
    status, doc, _ = api(token, "GET", "/v3/api-docs")
    paths = set(doc.get("paths", {})) if status == 200 and isinstance(doc, dict) else set()
    wanted = {"/api/v1/battery-insights", "/api/v1/battery-insights/history", "/api/v1/journey-estimates",
              "/api/v1/stations/nearby", "/api/v1/charging-sessions/summary"}
    check("OpenAPI document (authenticated, dev profile) lists every Phase 5 endpoint",
          wanted <= paths, f"{status} missing={sorted(wanted - paths)}")
    out = os.environ.get("EVORA_OPENAPI_OUT")
    if out and status == 200:
        with open(out, "w", encoding="utf-8", newline=chr(10)) as handle:
            json.dump(doc, handle, indent=2, sort_keys=True)
            handle.write(chr(10))


def cross_user():
    """Ravi against Asha's data. Each resource is tested on its own; an untestable one is a FAIL, not a skip."""
    token, bob_token, vid = need("token", "bob_token", "vid")
    now = datetime.now(timezone.utc)
    jid, sid, first = CTX.get("jid"), CTX.get("sid"), CTX.get("first_reading")
    paths = {"vehicle": f"/api/v1/vehicles/{vid}",
             "journey": jid and f"/api/v1/journeys/{jid}",
             "route": jid and CTX.get("route_id") and f"/api/v1/journeys/{jid}/routes/{CTX['route_id']}",
             "session": sid and f"/api/v1/charging-sessions/{sid}",
             "reading": first and f"/api/v1/battery-records/{first}"}
    for name, path in paths.items():
        if not path:
            check(f"cross-user GET of another user's {name} -> 404", False, "not tested: prerequisite missing")
            continue
        status = api(bob_token, "GET", path)[0]
        check(f"cross-user GET of another user's {name} -> 404", status == 404, str(status))
    # Valid bodies with the right versions, so only ownership can make these fail.
    status = api(bob_token, "PATCH", f"/api/v1/vehicles/{vid}", {"expectedSyncVersion": 2, "nickname": "Stolen"})[0]
    check("cross-user PATCH of another user's vehicle (valid body) -> 404", status == 404, str(status))
    status = api(bob_token, "DELETE", f"/api/v1/vehicles/{vid}?expectedSyncVersion=2")[0]
    check("cross-user DELETE of another user's vehicle (valid version) -> 404", status == 404, str(status))
    if sid and CTX.get("sid_version"):
        status = api(bob_token, "PATCH", f"/api/v1/charging-sessions/{sid}", {"expectedSyncVersion": CTX["sid_version"], "totalCostInr": 1})[0]
        check("cross-user PATCH of another user's session (valid body) -> 404", status == 404, str(status))
    else:
        check("cross-user PATCH of another user's session (valid body) -> 404", False, "not tested: prerequisite missing")
    status, body, _ = api(bob_token, "POST", "/api/v1/charging-sessions", {"vehicleId": vid, "dataSource": "MANUAL"})
    check("another user's vehicle id in a session body -> 400 on vehicleId", status == 400 and field_of(body) == "vehicleId", f"{status} {field_of(body)}")
    status = api(bob_token, "POST", "/api/v1/battery-records", {"records": [{"vehicleId": vid, "recordedAt": iso(now), "dataSource": "MANUAL", "socPct": 1}]})[0]
    check("another user's vehicle id in a reading -> 400", status == 400, str(status))
    filters = [api(bob_token, "GET", f"/api/v1/battery-records?vehicleId={vid}")[1]["records"] == [],
               api(bob_token, "GET", f"/api/v1/battery-records/latest?vehicleId={vid}")[0] == 404]
    if jid:
        filters += [api(bob_token, "GET", f"/api/v1/battery-records?journeyId={jid}")[1]["records"] == [],
                    api(bob_token, "GET", f"/api/v1/charging-sessions?journeyId={jid}")[1] == []]
    check("filters on another user's vehicle / journey return nothing", all(filters), str(filters))
    check("another user's lists contain none of the owner's records",
          api(bob_token, "GET", "/api/v1/vehicles")[1] == [] and api(bob_token, "GET", "/api/v1/journeys")[1] == []
          and api(bob_token, "GET", "/api/v1/charging-sessions")[1] == [])
    if first:
        status, ravi_vehicle, _ = api(bob_token, "POST", "/api/v1/vehicles", {"batterySpecId": SPEC_ID, "nickname": "Ravi EV"})
        check("reusing another user's client id -> 409, their reading untouched",
              api(bob_token, "POST", "/api/v1/battery-records", {"records": [{"id": first, "vehicleId": ravi_vehicle["id"], "recordedAt": iso(now), "dataSource": "MANUAL", "socPct": 1}]})[0] == 409
              and api(token, "GET", f"/api/v1/battery-records/{first}")[1]["socPct"] == 70)
        status = api(bob_token, "POST", "/api/v1/vehicles", {"id": vid, "batterySpecId": SPEC_ID, "nickname": "Hijack"})[0]
        check("creating with another user's vehicle id -> 409, nothing revealed", status == 409, str(status))
    else:
        check("reusing another user's client id -> 409, their reading untouched", False, "not tested: prerequisite missing")


def sync_feed():
    token, bob_token, vid = need("token", "bob_token", "vid")
    status, feed, _ = api(token, "GET", "/api/v1/sync/changes?cursor=0&limit=500")
    seqs = [c["changeSeq"] for c in feed["changes"]] if status == 200 else []
    check("owner's sync feed is gap-free from 1 and ends at latestCursor",
          status == 200 and seqs == list(range(1, len(seqs) + 1)) and feed["latestCursor"] == len(seqs) and not feed["hasMore"],
          f"{status} {len(seqs)} changes, latest={feed.get('latestCursor') if isinstance(feed, dict) else None}")
    owner_ids = {c["entityId"] for c in feed["changes"]} if status == 200 else set()
    check("owner's feed contains the vehicle", vid in owner_ids)
    status, other, _ = api(bob_token, "GET", "/api/v1/sync/changes?cursor=0&limit=500")
    leaked = owner_ids & {c["entityId"] for c in other["changes"]} if status == 200 else {"?"}
    check("another user's sync feed contains none of the owner's entities", status == 200 and not leaked, f"{status} leaked={len(leaked)}")
    status, page, _ = api(token, "GET", f"/api/v1/sync/changes?cursor={len(seqs)}&limit=500")
    check("pulling from latestCursor returns no changes", status == 200 and page["changes"] == [] and not page["hasMore"], str(status))
    check("sync limit above 500 -> 400", api(token, "GET", "/api/v1/sync/changes?cursor=0&limit=501")[0] == 400)


def vehicle_delete():
    token, vid = need("token", "vid")
    check("delete vehicle without expectedSyncVersion -> 400", api(token, "DELETE", f"/api/v1/vehicles/{vid}")[0] == 400)
    version = api(token, "GET", f"/api/v1/vehicles/{vid}")[1]["syncVersion"]
    deleted = api(token, "DELETE", f"/api/v1/vehicles/{vid}?expectedSyncVersion={version}")[0]
    after = api(token, "GET", f"/api/v1/vehicles/{vid}")[0]
    check("delete vehicle -> 204, then 404", deleted == 204 and after == 404, f"{deleted} then {after}")
    status = api(token, "GET", f"/api/v1/battery-insights?vehicleId={vid}")[0]
    check("insights of a deleted vehicle -> 404", status == 404, str(status))
    status, feed, _ = api(token, "GET", "/api/v1/sync/changes?cursor=0&limit=500")
    tomb = [c for c in feed["changes"] if c["entityId"] == vid and c["operation"] == "DELETE"]
    check("vehicle delete appears as a DELETE tombstone in the feed", len(tomb) == 1 and tomb[0]["vehicle"] is None, str(len(tomb)))
    status = api(token, "POST", "/api/v1/vehicles", {"id": vid, "batterySpecId": SPEC_ID, "nickname": "Nexon", "registrationNumber": "KA01AB1234"})[0]
    check("replaying the create of a deleted vehicle -> 410 Gone", status == 410, str(status))


def logout():
    token, good = need("token", "good")
    status, _, _ = call(browser(), REALM + "/logout", {"client_id": "evora-mobile", "refresh_token": good["refresh_token"]})
    check("logout (end session with the refresh token) -> 204", status == 204, str(status))
    status, _, body = call(browser(), REALM + "/token", {"grant_type": "refresh_token", "client_id": "evora-mobile", "refresh_token": good["refresh_token"]})
    check("refresh token is unusable after logout", status == 400 and "invalid_grant" in body, str(status))
    # F5-02: the app ends the Keycloak session with an RP-initiated logout whose id_token_hint travels in a
    # form-encoded POST body (never in the URL). Prove Keycloak accepts that form and really ends the session.
    alice, alice_pw = need("alice", "alice_pw")
    fresh, detail = login(alice, alice_pw)
    check("fresh login for the RP-initiated logout check", fresh is not None, detail)
    if fresh:
        status, headers, _ = call(browser(), REALM + "/logout", {"id_token_hint": fresh["id_token"], "client_id": "evora-mobile",
                                                               "post_logout_redirect_uri": REDIRECT})
        location = headers.get("Location", "")
        check("RP-initiated logout as a form POST (id_token_hint in the body) -> redirect to the app",
              status == 302 and location.startswith(REDIRECT) and "id_token_hint" not in location, f"{status} -> {location.split('?')[0]}")
        status, _, body = call(browser(), REALM + "/token", {"grant_type": "refresh_token", "client_id": "evora-mobile", "refresh_token": fresh["refresh_token"]})
        check("...and the session is ended: that login's refresh token is rejected", status == 400 and "invalid_grant" in body, str(status))
    status = api(token, "GET", "/api/v1/me")[0]
    check("OBSERVATION: an access token issued before logout is still accepted until it expires (<= 300 s; stateless API)", status == 200, str(status))


def main():
    for name, fn in [("identity", identity), ("api-auth", api_auth), ("profile", profile), ("vehicles", vehicles),
                     ("stations", stations), ("journeys", journeys), ("sessions", sessions),
                     ("session-rules", session_rules), ("battery", battery),
                     ("insights", insights), ("estimates", estimates), ("openapi", openapi),
                     ("cross-user", cross_user), ("sync-feed", sync_feed), ("vehicle-delete", vehicle_delete),
                     ("logout", logout)]:
        block(name, fn)
    if CTX.get("token"):
        print(json.dumps({"session": CTX.get("sid"), "logged": CTX.get("logged"), "user": claims(CTX["token"])[1]["sub"]}))


if __name__ == "__main__":
    try:
        main()
    finally:
        for outcome, name, detail in RESULTS:
            print(f"{outcome} {name}" + (f" :: {detail}" if detail else ""))
        failed = sum(r[0] == "FAIL" for r in RESULTS)
        print(f"TOTAL {len(RESULTS)} PASS {len(RESULTS) - failed} FAIL {failed}")
    sys.exit(1 if failed else 0)
