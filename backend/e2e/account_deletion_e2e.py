"""Live check of decision D2 (account deletion) against a real Keycloak 26.8.2 (committed realm) and the real API.

Step 1: DELETE /api/v1/me?confirm=true erases EVORA data (API). Step 2: Keycloak's application-initiated action
kc_action=delete_account deletes the sign-in account (no admin credentials anywhere).
Usage: python -I account_deletion_e2e.py <keycloak_base> <api_base> <spec_id> <station_id> <connector_id>
"""
import json
import os
import re
import secrets
import sys
import urllib.parse

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import phase3_e2e as e
from phase3_e2e import REALM, REDIRECT, api, auth_query, browser, call, check, claims, code_from, exchange, follow, pkce

RESULTS = e.RESULTS


def register_keep(email, password):
    """Registers through the hosted form and keeps the browser (its SSO cookies) for later actions."""
    verifier, challenge = pkce()
    state = secrets.token_urlsafe(12)
    b = browser()
    status, _, page = follow(b, REALM + "/registrations?" + auth_query(challenge, state))
    action = e.form_action(page, "kc-register-form")
    fields = {"email": email, "firstName": "Del", "lastName": "Ete", "password": password, "password-confirm": password}
    status, headers, page = call(b, action, fields)
    code = code_from(headers, state)
    status, tokens = exchange(code, verifier) if code else (None, None)
    return (tokens if status == 200 else None), b


def login_keep(email, password):
    verifier, challenge = pkce()
    state = secrets.token_urlsafe(12)
    b = browser()
    status, _, page = follow(b, REALM + "/auth?" + auth_query(challenge, state))
    action = e.form_action(page, "kc-form-login")
    status, headers, page = call(b, action, {"username": email, "password": password, "credentialId": ""})
    code = code_from(headers, state)
    if not code:
        return None, b
    status, tokens = exchange(code, verifier)
    return (tokens if status == 200 else None), b


def delete_identity(b, password):
    """Runs kc_action=delete_account in the user's browser session: Keycloak first asks for the password again
    (re-authentication), then shows a confirmation page. Returns (ok, detail)."""
    verifier, challenge = pkce()
    state = secrets.token_urlsafe(12)
    status, headers, page = follow(b, REALM + "/auth?" + auth_query(challenge, state) + "&kc_action=delete_account")
    steps = []
    reauth = e.form_action(page, "kc-form-login")
    if reauth:
        steps.append("re-authentication required")
        status, headers, page = call(b, reauth, {"password": password, "credentialId": ""})
        if status in (302, 303) and headers.get("Location", "").startswith("http"):
            status, headers, page = follow(b, headers["Location"])
    actions = [a for a in re.findall(r'<form[^>]*action="([^"]+)"', page) if "login-actions" in a]
    if status != 200 or not actions or "delete" not in page.lower():
        return False, f"no confirmation page after {steps} (status {status})"
    steps.append("confirmation page shown")
    status, headers, page = call(b, e.html.unescape(actions[0]), {})
    location = headers.get("Location", "")
    if status in (302, 303) and location.startswith("http"):
        status, headers, page = follow(b, location)
        location = headers.get("Location", "")
    title = re.search(r"(?s)<title>(.*?)</title>", page)
    message = re.search(r'(?s)id="kc-page-title"[^>]*>(.*?)<', page) or re.search(r'(?s)class="instruction"[^>]*>(.*?)<', page)
    shown = " | ".join(" ".join(e.html.unescape(m.group(1)).split()) for m in (title, message) if m)
    # Success is judged by its effects (refresh rejected, sign-in fails, e-mail re-registrable), checked by the caller.
    return True, f"{'; '.join(steps)}; confirm -> status {status}, app redirect {location.startswith(REDIRECT)}, page: {shown[:120]!r}"


def refresh(tokens):
    status, _, body = call(browser(), REALM + "/token", {"grant_type": "refresh_token", "client_id": "evora-mobile",
                                                          "refresh_token": tokens["refresh_token"]})
    return status, body


def main():
    spec = e.SPEC_ID
    password = secrets.token_urlsafe(18) + "aA1!"

    # --- Complete deletion: EVORA data, then the Keycloak account -------------------------------------------
    email = f"delete-{secrets.token_hex(4)}@example.test"
    tokens, b = register_keep(email, password)
    check("register user to delete", tokens is not None)
    token = tokens["access_token"]
    sub = claims(token)[1]["sub"]
    check("profile and vehicle created", api(token, "GET", "/api/v1/me")[0] == 200
          and api(token, "POST", "/api/v1/vehicles", {"batterySpecId": spec, "nickname": "To delete"})[0] == 201)
    check("DELETE /api/v1/me without confirm -> 400", api(token, "DELETE", "/api/v1/me")[0] == 400)
    check("DELETE /api/v1/me without a token -> 401", api(None, "DELETE", "/api/v1/me?confirm=true")[0] == 401)
    status, body, _ = api(token, "DELETE", "/api/v1/me?confirm=true")
    check("DELETE /api/v1/me?confirm=true -> 200, EVORA data erased, identity deletion reported as still pending",
          status == 200 and body["evoraDataDeleted"] is True and body["identityAccountDeleted"] is False
          and body["identityAccountAction"] == "delete_account", str(status))
    status, body, _ = api(token, "GET", "/api/v1/me")
    check("old access token -> 403 Account deleted (profile not recreated)", status == 403 and body.get("title") == "Account deleted", str(status))
    check("old access token cannot list or create vehicles", api(token, "GET", "/api/v1/vehicles")[0] == 403
          and api(token, "POST", "/api/v1/vehicles", {"batterySpecId": spec, "nickname": "Zombie"})[0] == 403)
    check("repeated DELETE /api/v1/me is idempotent -> 200", api(token, "DELETE", "/api/v1/me?confirm=true")[0] == 200)

    ok, detail = delete_identity(b, password)
    check("Keycloak kc_action=delete_account flow completed (re-authenticate + confirm)", ok, detail)
    status, body = refresh(tokens)
    check("refresh token is rejected after the Keycloak account is deleted", status == 400 and "invalid_grant" in body, str(status))
    check("password sign-in fails after deletion", login_keep(email, password)[0] is None)
    again, _ = register_keep(email, password)
    check("the e-mail address can register again (the old account no longer exists)", again is not None)
    if again:
        new_sub = claims(again["access_token"])[1]["sub"]
        check("a new registration gets a new subject and a fresh, empty EVORA profile",
              new_sub != sub and api(again["access_token"], "GET", "/api/v1/me")[0] == 200
              and api(again["access_token"], "GET", "/api/v1/vehicles")[1] == [])
    check("the old access token stays refused (<= 300 s lifetime, tombstone)", api(token, "GET", "/api/v1/me")[0] == 403)

    # --- Partial failure: EVORA data erased, Keycloak step abandoned ------------------------------------------
    email2 = f"abandon-{secrets.token_hex(4)}@example.test"
    tokens2, _ = register_keep(email2, password)
    token2 = tokens2["access_token"]
    check("second user: DELETE /api/v1/me -> 200", api(token2, "DELETE", "/api/v1/me?confirm=true")[0] == 200)
    relogin, b2 = login_keep(email2, password)
    check("PARTIAL FAILURE: Keycloak step skipped -> sign-in still works (account exists)", relogin is not None)
    if relogin:
        status, body, _ = api(relogin["access_token"], "GET", "/api/v1/me")
        check("...but a fresh token for that subject gets 403 Account deleted (no data, no resurrection)",
              status == 403 and claims(relogin["access_token"])[1]["sub"] == claims(token2)[1]["sub"], str(status))
        ok, detail = delete_identity(b2, password)
        check("RECOVERY: running kc_action=delete_account later completes the deletion", ok, detail)
        check("...the refresh token of the re-login is rejected", refresh(relogin)[0] == 400)
        check("...after which sign-in fails", login_keep(email2, password)[0] is None)


if __name__ == "__main__":
    try:
        main()
    finally:
        for outcome, name, detail in RESULTS:
            print(f"{outcome} {name}" + (f" :: {detail}" if detail else ""))
        print(f"TOTAL {len(RESULTS)} PASS {sum(r[0] == 'PASS' for r in RESULTS)} FAIL {sum(r[0] == 'FAIL' for r in RESULTS)}")
