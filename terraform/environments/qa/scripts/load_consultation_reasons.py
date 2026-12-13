"""Loads the initial consultation reasons into the QA catalog. The Desktop cannot create them.

Usage: python terraform/environments/qa/scripts/load_consultation_reasons.py <QA API base URL>

It signs in as the QA administrator, asking for the password, and can be run again: reasons that
already exist are skipped. Only HTTPS URLs are accepted, so a local database is never touched.
"""

import getpass
import json
import sys
import urllib.error
import urllib.request

# Fixed ids from the V2 migration of MS-Service-Catalog.
SPECIALTIES = {
    name: f"3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e{suffix}"
    for name, suffix in (("general", "01"), ("retina", "02"), ("glaucoma", "03"),
                         ("cornea", "04"), ("pediatric", "05"))
}

# (code, name shown to users, specialty, minutes)
REASONS = (
    ("GEN-CONSULT", "Consulta general", "general", 30),
    ("GEN-REFRACTION", "Medida de la vista (lentes)", "general", 30),
    ("GEN-CATARACT", "Evaluación de catarata", "general", 30),
    ("COR-RED-EYE", "Ojo rojo o conjuntivitis", "cornea", 20),
    ("COR-DRY-EYE", "Ojo seco", "cornea", 30),
    ("COR-KERATOCONUS", "Queratocono", "cornea", 45),
    ("GLA-CONTROL", "Control de glaucoma", "glaucoma", 30),
    ("RET-EXAM", "Examen de retina", "retina", 45),
    ("RET-DIABETIC", "Retinopatía diabética", "retina", 45),
    ("PED-CHECKUP", "Control visual infantil", "pediatric", 30),
    ("PED-STRABISMUS", "Estrabismo u ojo perezoso", "pediatric", 45),
)


def post(url, body, cookie=None):
    headers = {"Content-Type": "application/json", "X-Session-Request": "1"}
    if cookie:
        headers["Cookie"] = cookie
    request = urllib.request.Request(url, data=json.dumps(body).encode("utf-8"), headers=headers)
    return urllib.request.urlopen(request, timeout=30)


def main(arguments):
    if len(arguments) != 1 or not arguments[0].startswith("https://"):
        sys.exit("Pass the QA API base URL, e.g. https://<id>.execute-api.us-east-1.amazonaws.com/qa")
    base_url = arguments[0].rstrip("/")

    username = input("Administrator username [admin.foraf]: ").strip() or "admin.foraf"
    password = getpass.getpass("Administrator password: ")
    try:
        with post(f"{base_url}/api/auth/staff/login", {"username": username, "password": password}) as response:
            cookie = response.headers["Set-Cookie"].split(";")[0]
    except urllib.error.HTTPError as error:
        sys.exit(f"Sign-in failed with HTTP {error.code}.")

    failed = 0
    for code, name, specialty, minutes in REASONS:
        reason = {"specialtyId": SPECIALTIES[specialty], "code": code, "name": name,
                  "durationMinutes": minutes, "requiresPreparation": False}
        try:
            with post(f"{base_url}/api/v1/services", reason, cookie):
                print(f"Created: {name}")
        except urllib.error.HTTPError as error:
            if error.code == 409:
                print(f"Already there: {name}")
            else:
                failed += 1
                print(f"Failed with HTTP {error.code}: {name}")

    with post(f"{base_url}/api/auth/logout", {}, cookie):
        pass
    if failed:
        sys.exit(f"{failed} consultation reasons could not be created.")


if __name__ == "__main__":
    main(sys.argv[1:])
