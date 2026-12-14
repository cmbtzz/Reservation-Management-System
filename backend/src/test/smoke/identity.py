"""Run against an isolated local deployment: python identity.py https://localhost:8443."""
import json
import secrets
import ssl
import sys
from urllib.error import HTTPError
from urllib.request import Request, urlopen

base = sys.argv[1].rstrip("/") + "/api/v1"
context = ssl._create_unverified_context() if base.startswith("https://localhost:") else None

def call(path, method="GET", payload=None, token=None, expected=200):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    request = Request(base + path, json.dumps(payload).encode() if payload is not None else None,
                      headers, method=method)
    try:
        response = urlopen(request, context=context, timeout=10)
    except HTTPError as error:
        response = error
    with response:
        result = json.load(response)
        assert response.status == expected, (path, response.status, result.get("code"))
        assert result["traceId"]
        return result["data"]

account = "smoke_" + secrets.token_hex(8)
password = secrets.token_hex(18)
credentials = {"account": account, "password": password}
call("/auth/register", "POST", {**credentials, "name": "Integration Student"}, expected=201)
session = call("/auth/login", "POST", credentials)
assert session["role"] == "STUDENT"
token = session["token"]
assert call("/me", token=token)["account"] == account
call("/me", "PATCH", {"contact": "test@campus.invalid"}, token)
assert call("/me", token=token)["contact"] == "test@campus.invalid"
call("/admin/statistics", token=token, expected=403)
for attempt in range(5):
    call("/auth/login", "POST", {"account": account, "password": "invalid"}, expected=401)
call("/auth/login", "POST", credentials, expected=401)
print("Student registration, JWT, profile, role enforcement and login lock passed.")

