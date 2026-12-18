"""Run on a disposable deployment initialized with deploy/demo/seed.sql."""
from datetime import datetime, timedelta, timezone
import json
import os
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from uuid import uuid4


def call(method, path, token=None, body=None, expected=200):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = json.dumps(body).encode() if body is not None else None
    req = Request(os.environ["RMS_TEST_API"] + path, data, headers, method=method)
    try:
        response = urlopen(req, timeout=10)
    except HTTPError as exc:
        response = exc
    with response:
        result = json.load(response)
        assert response.status == expected, (method, path, response.status, result)
        return result.get("data") if expected < 400 else result["code"]


def main():
    def login(account):
        return call("POST", "/auth/login", body={"account": account, "password": "CampusDemo2026!"})["token"]

    admin, student = login("demo.admin"), login("demo.student")
    def create(kind, **body):
        return call("POST", "/admin/" + kind, admin, body, 201)["id"]

    name = "venue-" + uuid4().hex
    building = create("buildings", name=name)
    room = create("rooms", buildingId=building, name="R", floor="1F", status="OPEN")
    seat = create("seats", roomId=room, seatNo="A", status="AVAILABLE", attributes=[])
    bp, rp, sp = f"/admin/buildings/{building}", f"/admin/rooms/{room}", f"/admin/seats/{seat}"
    assert call("DELETE", bp, admin, expected=409) == "BUILDING_NOT_EMPTY"
    assert call("DELETE", rp, admin, expected=409) == "ROOM_NOT_EMPTY"
    call("DELETE", sp, student, expected=403)
    day = datetime.now(timezone(timedelta(hours=8))).date() + timedelta(days=1)
    call("PUT", rp + "/opening-rules", admin, [{"weekday": day.isoweekday(), "effectiveFrom": str(day),
                                                 "startTime": "08:00", "endTime": "20:00"}])
    slot = {"seatId": seat, "startAt": f"{day}T10:00:00+08:00", "endAt": f"{day}T11:00:00+08:00"}
    booking = call("POST", "/reservations", student, slot, 201)
    assert call("DELETE", sp, admin, expected=409) == "ACTIVE_RESERVATIONS"
    call("POST", "/reservations/" + str(booking["id"]) + "/cancel", student)
    call("DELETE", sp, admin)
    call("DELETE", sp, admin, expected=404)
    call("POST", "/reservations", student, slot, 404)
    rooms = call("GET", f"/rooms/schedule?date={day}", student)
    selected = next(r for r in rooms if r["id"] == room)
    assert selected["capacity"] == 0 and selected["seats"] == []
    next_seat = create("seats", roomId=room, seatNo="A", status="AVAILABLE")
    call("DELETE", f"/admin/seats/{next_seat}", admin)
    call("DELETE", rp, admin)
    call("DELETE", bp, admin)
    saved = call("GET", "/admin/venues", admin)
    for key, ident, kind in [("buildings", building, "building"), ("rooms", room, "study_room"), ("seats", seat, "seat")]:
        assert all(item["id"] != ident for item in saved[key])
        logs = call("GET", f"/admin/audit-logs?targetType={kind}&targetId={ident}", admin)
        assert sum(log["action"] == "DELETE" for log in logs) == 1
    assert all(rule["roomId"] != room for rule in saved["rules"])
    assert all(r["id"] != room for r in call("GET", "/rooms", student))
    assert any(r["id"] == booking["id"] and r["seatNo"] == "A" and r["status"] == "CANCELLED"
               for r in call("GET", "/reservations/mine", student))
    assert create("buildings", name=name) != building
    print("Venue deletion acceptance passed")


if __name__ == "__main__":
    main()
