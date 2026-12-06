"""Exercise the deployed session through the public same-origin endpoints."""

import json
import secrets
import sys
from http.cookiejar import CookieJar
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import HTTPCookieProcessor, Request, build_opener


def check_session(base):
    jar = CookieJar()
    client = build_opener(HTTPCookieProcessor(jar))
    endpoint = urlsplit(base)
    origin = f"{endpoint.scheme}://{endpoint.netloc}"

    def request(path, method="GET", payload=None, cookie=None):
        headers = {"Origin": origin, "X-Session-Request": "1"} if method != "GET" else {}
        if payload is not None:
            headers["Content-Type"] = "application/json"
        if cookie is not None:
            headers["Cookie"] = f"foraf_session={cookie}"
        data = json.dumps(payload).encode() if payload is not None else None
        message = Request(base + path, data=data, headers=headers, method=method)
        try:
            with client.open(message, timeout=20) as response:
                return response.status, response.headers, response.read()
        except HTTPError as response:
            return response.code, response.headers, response.read()

    def expect(expected, path, **options):
        status, headers, body = request(path, **options)
        if status != expected:
            raise RuntimeError(f"{path}: expected HTTP {expected}, got HTTP {status}")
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
