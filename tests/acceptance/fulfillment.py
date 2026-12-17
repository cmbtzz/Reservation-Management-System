"""Live fulfillment tests. Run against the disposable demo database used by live.py."""
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta
from time import monotonic, sleep
import subprocess

from live import CONTAINER, TZ, call, login, ok, sql


def wait_for(check, timeout=85):
    end = monotonic() + timeout
    while monotonic() < end:
        if check():
            return
        sleep(.5)
    raise AssertionError("Timed out waiting for database condition")


def main():
    # Dedicated names, users, room and seat. A repeat run receives fresh IDs.
    base = int(sql("SELECT GREATEST(41000, COALESCE(MAX(id),0)+20) FROM reservation"))
    uid = int(sql("SELECT GREATEST(41000, COALESCE(MAX(id),0)+20) FROM user_account"))
    room = int(sql("SELECT GREATEST(41000, COALESCE(MAX(id),0)+20) FROM study_room"))
    seat = int(sql("SELECT GREATEST(41000, COALESCE(MAX(id),0)+20) FROM seat"))
    student_name, admin_name = f"qa.s.{uid}", f"qa.a.{uid}"
    sql(f"""
        START TRANSACTION;
        INSERT INTO user_account(id,account,password_hash,name,role)
          SELECT {uid},'{student_name}',password_hash,'QA student','STUDENT' FROM user_account WHERE account='demo.student';
        INSERT INTO user_account(id,account,password_hash,name,role)
          SELECT {uid+1},'{admin_name}',password_hash,'QA admin','ADMIN' FROM user_account WHERE account='demo.admin';
        INSERT INTO study_room(id,building_id,name) VALUES({room},1,'qa-{room}');
        INSERT INTO seat(id,room_id,seat_no) VALUES({seat},{room},'Q1');
        INSERT INTO opening_rule(room_id,weekday,start_time,end_time,valid_from)
          VALUES ({room},WEEKDAY(CURRENT_DATE+INTERVAL 1 DAY)+1,'08:00','20:00',CURRENT_DATE);
        INSERT INTO seat_availability_period(seat_id,available_from) VALUES({seat},CURRENT_DATE);
        COMMIT;
    """)
    student, admin = login(student_name), login(admin_name)
    def post(path, token, payload):
        return call("POST", path, token, json=payload)

    for i in range(3):
        rid = base+i
        sql(f"""
            INSERT INTO reservation(id,reservation_no,user_id,seat_id,start_at,end_at,checkin_deadline,status,released_at)
            VALUES({rid},'QA-{rid}',{uid},{seat},NOW()-INTERVAL {i+1} DAY-INTERVAL 15 MINUTE,
                   NOW()-INTERVAL {i+1} DAY+INTERVAL 30 MINUTE,NOW()-INTERVAL {i+1} DAY,'NO_SHOW',NOW()-INTERVAL {i+1} DAY);
            INSERT INTO violation(reservation_id,occurred_at) VALUES({rid},NOW()-INTERVAL {i+1} DAY);
        """)
        vid=int(sql(f"SELECT id FROM violation WHERE reservation_id={rid}"))
        path=f"/admin/violations/{vid}/review"
        ok(post(path,admin,{"decision":"CONFIRM","reason":"QA evidence"}))
        duplicate=post(path,admin,{"decision":"CONFIRM","reason":"QA duplicate"})
        assert duplicate.status_code==409, duplicate.text
    start=(datetime.now(TZ)+timedelta(days=1)).replace(hour=14,minute=0,second=0,microsecond=0)
    slot={"seatId":seat,"startAt":start.isoformat(),"endAt":(start+timedelta(hours=1)).isoformat()}
    suspended=post("/reservations",student,slot)
    assert suspended.status_code==409 and suspended.json()["code"]=="CREDIT_SUSPENDED",suspended.text
    ok(post(f"/violations/{vid}/appeal",student,{"text":"QA appeal"}))
    ok(post(path,admin,{"decision":"REVOKE","reason":"QA reversal"}))
    assert post(path,admin,{"decision":"REVOKE","reason":"QA duplicate"}).status_code==409
    ok(post("/reservations",student,slot))
    assert sql(f"SELECT count(*) FROM violation_event WHERE violation_id={vid}")=="3"
    print("PASS three confirmed events suspend, appeal and revocation restore booking, duplicate review rejected",flush=True)

    rid=base+10
    sql(f"""INSERT INTO reservation(id,reservation_no,user_id,seat_id,start_at,end_at,checkin_deadline)
            VALUES({rid},'QA-{rid}',{uid},{seat},NOW()-INTERVAL 1 MINUTE,NOW()+INTERVAL 30 MINUTE,NOW()+INTERVAL 14 MINUTE);""")
    manual=f"/admin/reservations/{rid}/manual-check-in"
    assert post(manual,student,{"reason":"QA"}).status_code==403
    ok(post(manual,admin,{"reason":"Verified in person"}))
    assert sql(f"SELECT method,operator_id FROM check_in WHERE reservation_id={rid}")==f"MANUAL\t{uid+1}"
    assert sql(f"SELECT count(*) FROM audit_log WHERE operator_id={uid+1} AND target_id={rid} AND action='MANUAL_CHECK_IN'")=="1"
    ok(post(f"/reservations/{rid}/check-out",student,{}))
    print("PASS manual check-in authorization and audit; checkout",flush=True)

    # Hold the reservation row while its cutoff passes. Detect the scanner's
    # blocked lock request in MySQL, then send the competing student request.
    race=base+11
    sql(f"""INSERT INTO reservation(id,reservation_no,user_id,seat_id,start_at,end_at,checkin_deadline)
            VALUES({race},'QA-{race}',{uid},{seat},NOW()-INTERVAL 14 MINUTE,NOW()+INTERVAL 20 MINUTE,NOW()+INTERVAL 3 SECOND)""")
    mysql='MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --unbuffered -N -B -u"$MYSQL_USER" "$MYSQL_DATABASE"'
    command=["docker","exec","-i",CONTAINER,"sh","-c",mysql]
    with subprocess.Popen(command,stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True) as holder:
        holder.stdin.write(f"START TRANSACTION; SELECT id FROM reservation WHERE id={race} FOR UPDATE; SELECT CONNECTION_ID();\n")
        holder.stdin.flush()
        assert holder.stdout.readline().strip()==str(race)
        assert int(holder.stdout.readline().strip()) > 0
        try:
            def scanner_waiting():
                # The scanner locks the user before waiting on our reservation.
                # Only this fixture uses that account. NOWAIT makes that observable
                # with the ordinary application's database grants.
                probe=subprocess.run(command,input=f"START TRANSACTION; SELECT id FROM user_account WHERE id={uid} FOR UPDATE NOWAIT; ROLLBACK;",text=True,capture_output=True)
                if probe.returncode==0:
                    return False
                assert "3572" in probe.stderr,probe.stderr
                return True
            wait_for(scanner_waiting)
            with ThreadPoolExecutor(max_workers=1) as pool:
                attempt=pool.submit(post,f"/reservations/{race}/check-in",student,{"code":"123456"})
                sleep(.3)
                holder.stdin.write("COMMIT;\n");holder.stdin.flush()
                result=attempt.result(timeout=30)
                assert result.status_code==409,result.text
        finally:
            holder.stdin.write("ROLLBACK;\nquit\n");holder.stdin.close()
    wait_for(lambda:sql(f"SELECT status FROM reservation WHERE id={race}")=="NO_SHOW")
    def counts():
        return sql(f"SELECT (SELECT count(*) FROM check_in WHERE reservation_id={race}),(SELECT count(*) FROM violation WHERE reservation_id={race})")
    assert counts()=="0\t1"
    sleep(62)
    assert counts()=="0\t1"
    print("PASS contested expiry/check-in and repeat scheduler pass: NO_SHOW, 0 check-ins, 1 candidate",flush=True)


if __name__=="__main__":
    main()
