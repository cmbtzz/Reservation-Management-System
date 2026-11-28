"""Additional API acceptance using the same local-only fixture setup as live.py."""
import time
from live import sql, ok, call, login


def main():
    student, admin = login("demo.student"), login("demo.admin")
    sql("""INSERT INTO reservation(id,reservation_no,user_id,seat_id,start_at,end_at,checkin_deadline)
           VALUES (40001,'EXPIRE-TEST',1,1,NOW()-INTERVAL 21 MINUTE,NOW()+INTERVAL 20 MINUTE,NOW()-INTERVAL 6 MINUTE),
                  (40002,'MANUAL-TEST',3,2,NOW()-INTERVAL 1 MINUTE,NOW()+INTERVAL 30 MINUTE,NOW()+INTERVAL 14 MINUTE);""")
    assert call("POST","/admin/reservations/40002/manual-check-in",student,json={"reason":"测试现场核对"}).status_code==403
    ok(call("POST","/admin/reservations/40002/manual-check-in",admin,json={"reason":"测试现场核对"}))
    assert sql("SELECT method,operator_id FROM check_in WHERE reservation_id=40002")=="MANUAL\t2"
    assert int(sql("SELECT COUNT(*) FROM audit_log WHERE operator_id=2 AND target_id=40002"))==1
    assert call("POST","/reservations/40001/check-in",student,json={"code":"461209"}).status_code==409
    for _ in range(80):
        if sql("SELECT status FROM reservation WHERE id=40001")=="NO_SHOW":
            break
        time.sleep(1)
    assert sql("SELECT COUNT(*) FROM violation WHERE reservation_id=40001")=="1"
    # A repeat scan must not introduce a duplicate candidate.
    time.sleep(62)
    assert sql("SELECT COUNT(*) FROM violation WHERE reservation_id=40001")=="1"
    print("PASS: manual audit, deadline and repeated timeout scan")


if __name__=="__main__":
    main()
