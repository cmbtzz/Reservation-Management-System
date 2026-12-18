"""Runtime acceptance against a disposable MySQL database loaded with deploy/demo/seed.sql.

Set RMS_TEST_DB_CONTAINER to the disposable container name. Requires requests, Python 3.10+
and docker CLI. Never use a shared database; fixtures deliberately use fixed test identifiers.
"""
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
import csv as csv_reader
import io
import math
import os
import subprocess
import threading
import time
import json
import requests

BASE = os.environ.get("RMS_TEST_API", "http://127.0.0.1:8080/api/v1")
CONTAINER = os.environ["RMS_TEST_DB_CONTAINER"]
TZ = timezone(timedelta(hours=8))
PASSWORD = "CampusDemo2026!"


def sql(statement):
    result = subprocess.run(
        ["docker", "exec", "-i", CONTAINER, "sh", "-c",
         'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -N -B -u"$MYSQL_USER" "$MYSQL_DATABASE"'],
        input=statement, text=True, capture_output=True, check=True)
    return result.stdout.strip()


def call(method, path, token=None, **options):
    headers = {"Authorization": f"Bearer {token}"} if token else {}
    return requests.request(method, BASE + path, headers=headers, timeout=35, **options)


def ok(response):
    assert response.ok, (response.status_code, response.text[:200])
    return response.json()["data"]


def login(account):
    return ok(call("POST", "/auth/login", json={"account": account, "password": PASSWORD}))["token"]


def door_code(admin, room):
    deadline = time.monotonic() + 10
    while time.monotonic() < deadline:
        data = ok(call("GET", f"/admin/rooms/{room}/door-code", admin))
        if data["status"] == "ACTIVE":
            return data["code"]
        time.sleep(.25)
    raise AssertionError("No automatic code for room " + str(room))


def burst(label, count, operation, target, allowed=(200,)):
    gate = threading.Barrier(count)
    def execute(i):
        gate.wait(timeout=30)
        start = time.perf_counter()
        response = operation(i)
        return response.status_code, time.perf_counter() - start
    with ThreadPoolExecutor(max_workers=count) as pool:
        samples = list(pool.map(execute, range(count)))
    stats = {}
    for code in sorted(set(row[0] for row in samples)):
        durations = sorted(t for status, t in samples if status == code)
        stats[code] = {"count": len(durations), "p95_seconds": round(durations[math.ceil(.95*len(durations))-1], 3)}
    print(json.dumps({"scenario": label, "workers": count, "results": stats}), flush=True)
    assert all(s in allowed for s in stats), stats
    assert any(200 <= s < 300 for s in stats), stats
    assert all(v["p95_seconds"] <= target for s, v in stats.items() if s < 300), stats
    return stats


def main():
    assert sql("SELECT COUNT(*) FROM user_account WHERE account LIKE 'perf.%'") == "0", "Use a fresh disposable DB"
    student, peer, admin = [login("demo." + role) for role in ("student", "peer", "admin")]
    assert call("GET", "/admin/statistics", student).status_code == 403
    dates = {"roomId": 1, "fromDate": "2026-11-02", "toDate": "2026-11-02"}
    report = ok(call("GET", "/admin/statistics", admin, params=dates))
    assert (float(report["reservationRate"]), float(report["checkInRate"])) == (.625, .5), report
    csv = call("GET", "/admin/statistics.csv", admin, params=dates)
    assert csv.ok and "text/csv" in csv.headers["Content-Type"] and len(csv.content) > 20
    csv_rows = list(csv_reader.reader(io.StringIO(csv.content.decode("utf-8-sig"))))
    assert ["reservationRate", "0.625"] in csv_rows and ["checkInRate", "0.5"] in csv_rows, csv_rows
    now = datetime.now(TZ)
    start = (now + timedelta(days=1)).replace(hour=14, minute=0, second=0, microsecond=0)
    period = {"startAt": start.isoformat(), "endAt": (start + timedelta(hours=1)).isoformat()}
    def book(token, seat):
        return call("POST", "/reservations", token, json=dict(seatId=seat, **period))
    same_seat = burst("two students, same seat", 2, lambda i: book((student,peer)[i], 1), 3, (201,409))
    assert same_seat[201]["count"] == 1
    winner = int(sql("SELECT user_id FROM reservation WHERE status='PENDING' AND seat_id=1"))
    winner_token = student if winner == int(sql("SELECT id FROM user_account WHERE account='demo.student'")) else peer
    rid = sql("SELECT id FROM reservation WHERE status='PENDING' AND seat_id=1")
    ok(call("POST", f"/reservations/{rid}/cancel", winner_token))
    same_user = burst("one student, two seats", 2, lambda i: book(student, i+1), 3, (201,409))
    assert same_user[201]["count"] == 1
    # Use 60 seats for query benchmark and a separate room for the 100 check-ins.
    sql("INSERT INTO study_room(id,building_id,name,status) VALUES (9000,1,'Load room','OPEN');")
    seats = [(10000+i, 1 if i < 58 else 9000, f"P{i:03}") for i in range(158)]
    sql("INSERT INTO seat(id,room_id,seat_no) VALUES " + ",".join(f"({s},{r},'{n}')" for s,r,n in seats))
    sql("INSERT INTO seat_availability_period(seat_id,available_from) SELECT id,CURRENT_DATE FROM seat WHERE id>=10000;")
    sql("INSERT INTO opening_rule(room_id,weekday,start_time,end_time,valid_from) SELECT 9000,weekday,'00:00','23:59',CURRENT_DATE FROM opening_rule WHERE room_id=1 AND valid_until IS NULL;")
    values = ",".join(f"({20000+i},'perf.{i}',@h,'P{i}','STUDENT')" for i in range(300))
    sql("SET @h=(SELECT password_hash FROM user_account WHERE account='demo.student'); INSERT INTO user_account(id,account,password_hash,name,role) VALUES "+values)
    with ThreadPoolExecutor(max_workers=12) as pool:
        tokens = list(pool.map(lambda i: login(f"perf.{i}"), range(300)))
    assert len(ok(call("GET","/rooms/1/seats", tokens[0], params=period))) == 60
    burst("seat query, 60 seats", 300, lambda i: call("GET", "/rooms/1/seats",tokens[i],params=period), 3)
    burst("peak booking, 58 competing seats", 100, lambda i: book(tokens[i],10000+i%58), 3, (201,409))
    # Independent students and seats with check-in windows open now.
    values = ",".join(f"({30000+i},'P-CI-{i}',{20000+i},{10058+i},NOW()-INTERVAL 1 MINUTE,NOW()+INTERVAL 1 HOUR,NOW()+INTERVAL 14 MINUTE,'PENDING')" for i in range(100))
    sql("INSERT INTO reservation(id,reservation_no,user_id,seat_id,start_at,end_at,checkin_deadline,status) VALUES "+values)
    code = door_code(admin, 9000)
    burst("check-in",100,lambda i:call("POST",f"/reservations/{30000+i}/check-in",tokens[i],json={"code":code}),2)
    print("PASS", flush=True)


if __name__ == "__main__":
    main()
