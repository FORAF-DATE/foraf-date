"""Exercise the deployed session through the public same-origin endpoints."""

import json
import secrets
import sys
import time
from http.cookiejar import CookieJar
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPCookieProcessor, Request, build_opener

UNAVAILABLE_STATUSES = {502, 503, 504}
UNAVAILABLE_RETRIES = 6
UNAVAILABLE_DELAY_SECONDS = 5


def check_session(base):
    jar = CookieJar()
    client = build_opener(HTTPCookieProcessor(jar))
    endpoint = urlsplit(base)
    origin = f"{endpoint.scheme}://{endpoint.netloc}"
    if endpoint.scheme not in {"http", "https"} or not endpoint.netloc:
        raise ValueError(f"Expected an absolute HTTP(S) base URL, got {base!r}")
    print(f"Smoke test base URL: {base}; request Origin: {origin}")

    def request(path, method="GET", payload=None, cookie=None):
        headers = {"Origin": origin, "X-Session-Request": "1"} if method != "GET" else {}
        if payload is not None:
            headers["Content-Type"] = "application/json"
        if cookie is not None:
            headers["Cookie"] = f"foraf_session={cookie}"
        data = json.dumps(payload).encode() if payload is not None else None
        message = Request(base + path, data=data, headers=headers, method=method)
        # A backend that just turned healthy can still answer 502, 503 or 504 for a few seconds.
        # Only reads are repeated, so a registration or a login is never sent twice.
        attempts = UNAVAILABLE_RETRIES + 1 if method == "GET" else 1
        for attempt in range(1, attempts + 1):
            try:
                with client.open(message, timeout=20) as response:
                    return response.status, response.headers, response.read(), response.geturl()
            except HTTPError as response:
                if response.code not in UNAVAILABLE_STATUSES or attempt == attempts:
                    return response.code, response.headers, response.read(), response.geturl()
            except URLError:
                if attempt == attempts:
                    raise
            print(f"{path}: service not ready (attempt {attempt}/{attempts}); retrying in {UNAVAILABLE_DELAY_SECONDS}s")
            time.sleep(UNAVAILABLE_DELAY_SECONDS)

    def expect(expected, path, **options):
        status, headers, body, response_url = request(path, **options)
        if status != expected:
            safe_headers = {
                name: value
                for name, value in headers.items()
                if name.lower() not in {"set-cookie", "authorization"}
            }
            response_body = body.decode("utf-8", errors="replace")[:2000]
            raise RuntimeError(
                f"{path}: expected HTTP {expected}, got HTTP {status}; "
                f"url={response_url}; headers={safe_headers}; body={response_body!r}"
            )
        return headers, body

    credentials = {"username": f"cookie.smoke.{secrets.token_hex(5)}", "password": secrets.token_urlsafe(24)}
    expect(201, "/api/auth/patients/registration", method="POST",
           payload={**credentials, "passwordConfirmation": credentials["password"]})
    headers, identity = expect(200, "/api/auth/patients/login", method="POST", payload=credentials)
    cookie_header = headers.get("Set-Cookie", "").lower()
    if "httponly" not in cookie_header or (base.startswith("https:") and "secure" not in cookie_header):
        raise RuntimeError("Login did not set the required session cookie attributes")
    if json.loads(identity) != {"username": credentials["username"]}:
        raise RuntimeError("Login did not return the expected identity-only response")
    issued = next((cookie for cookie in jar if cookie.name == "foraf_session"), None)
    if issued is None:
        raise RuntimeError("The client did not store the login cookie")
    expect(200, "/api/auth/patients/me")
    expect(404, "/api/patients/me")  # The new patient is authenticated and has no profile yet.
    expect(204, "/api/auth/logout", method="POST")
    if any(cookie.name == "foraf_session" for cookie in jar):
        raise RuntimeError("Logout did not clear the session cookie")
    for path in ("/api/auth/patients/me", "/api/patients/me"):
        expect(401, path)
        expect(401, path, cookie=issued.value)
    print("Cookie delivery, authenticated access and cross-service revocation verified.")


if __name__ == "__main__":
    check_session(sys.argv[1].rstrip("/"))
