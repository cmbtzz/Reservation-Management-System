-- Run after init-venues.sql. Never attach sample history to existing accounts.
SET time_zone = '+08:00';
START TRANSACTION;
SET @today = CURRENT_DATE;
SET @admin_id = (SELECT id FROM user_account WHERE account='admin' AND role='ADMIN');
CREATE TEMPORARY TABLE demo_rooms AS
SELECT ROW_NUMBER() OVER (ORDER BY FIELD(b.name,'图书馆','第一教学楼','第二教学楼'),r.name) AS seq,
       r.id AS room_id
FROM building b JOIN study_room r ON r.building_id=b.id
WHERE (b.name,r.name) IN (('图书馆','101 自习室'),('图书馆','201 自习室'),
                          ('第一教学楼','101 东侧自习室'),('第一教学楼','102 西侧自习室'),
                          ('第二教学楼','201 东侧自习室'),('第二教学楼','202 西侧自习室'))
  AND b.deleted_at IS NULL AND r.deleted_at IS NULL AND r.status='OPEN'
  AND (SELECT COUNT(*) FROM seat s WHERE s.room_id=r.id AND s.deleted_at IS NULL AND s.status='AVAILABLE'
       AND s.seat_no IN ('A01','A02','A03','A04','A05','A06','A07','A08'))=8;

SET @load_demo = @admin_id IS NOT NULL AND (SELECT COUNT(*) FROM demo_rooms)=6
    AND NOT EXISTS (SELECT 1 FROM reservation)
    AND NOT EXISTS (SELECT 1 FROM user_account WHERE account IN ('demo.student','demo.peer'));

-- Same course-only password as deploy/demo/seed.sql.
SET @demo_hash = '$2b$10$53RJ4egUk3sH3bVVtX3w5.qTOG.Ldf7uNI.mM2Xrd/dWEyQ0.uZUe';
INSERT INTO user_account(account,password_hash,name,role,created_at)
SELECT account,@demo_hash,name,'STUDENT',@today - INTERVAL 7 DAY
FROM (SELECT 'demo.student' account,'林晓' name UNION ALL SELECT 'demo.peer','陈晨') students
WHERE @load_demo;
SET @student = (SELECT id FROM user_account WHERE account='demo.student');
SET @peer = (SELECT id FROM user_account WHERE account='demo.peer');

-- Six non-overlapping slots per day, rotating rooms and outcomes over the past six days.
CREATE TEMPORARY TABLE demo_slots (
    booking_no VARCHAR(48) PRIMARY KEY, user_id BIGINT, room_seq INT, seat_no VARCHAR(32),
    starts DATETIME, outcome VARCHAR(16), days_ago INT
) DEFAULT CHARSET=utf8mb4;
INSERT INTO demo_slots
WITH RECURSIVE days_back(d) AS (SELECT 1 UNION ALL SELECT d+1 FROM days_back WHERE d<6),
               slots(n) AS (SELECT 0 UNION ALL SELECT n+1 FROM slots WHERE n<5)
SELECT CONCAT('DEMO-H-',d,'-',n),IF(MOD(n,2)=0,@student,@peer),
       MOD(n+2*d,6)+1, CONCAT('A0',n+1),
       TIMESTAMP(@today - INTERVAL d DAY,MAKETIME(ELT(n+1,8,10,12,14,16,19),0,0)),
       CASE MOD(n+d,6) WHEN 0 THEN 'NO_SHOW' WHEN 1 THEN 'CANCELLED' ELSE 'COMPLETED' END,d
FROM days_back CROSS JOIN slots WHERE @load_demo;

-- The door screen generates a code only after the real clock reaches this slot.
SET @arrival = TIMESTAMP(CURRENT_DATE + INTERVAL (CURRENT_TIME >= '14:30:00') DAY,'14:30:00');
INSERT INTO demo_slots
SELECT 'DEMO-ARRIVAL',@student,1,'A01',@arrival,'PENDING',NULL WHERE @load_demo
UNION ALL
SELECT 'DEMO-NEXT',@peer,2,'A02',TIMESTAMP(@today + INTERVAL 1 DAY,'14:00:00'),'PENDING',NULL WHERE @load_demo;

INSERT INTO reservation(reservation_no,user_id,seat_id,start_at,end_at,checkin_deadline,
                        status,released_at,created_at,updated_at)
SELECT t.booking_no,t.user_id,s.id,t.starts,t.starts + INTERVAL 90 MINUTE,t.starts + INTERVAL 15 MINUTE,
       t.outcome,t.released,t.created,COALESCE(t.released,t.created)
FROM (
    SELECT d.*,
           CASE outcome WHEN 'COMPLETED' THEN starts + INTERVAL 85 MINUTE
                        WHEN 'CANCELLED' THEN starts - INTERVAL 1 HOUR
                        WHEN 'NO_SHOW' THEN starts + INTERVAL 15 MINUTE END AS released,
           IF(outcome='PENDING',NOW(),starts - INTERVAL 3 HOUR) AS created
    FROM demo_slots d
) t JOIN demo_rooms rm ON rm.seq=t.room_seq
JOIN seat s ON s.room_id=rm.room_id AND s.seat_no=t.seat_no AND s.deleted_at IS NULL
ORDER BY t.starts;

INSERT INTO check_in(reservation_id,checked_in_at,checked_out_at,method,operator_id)
SELECT r.id,r.start_at + INTERVAL 3 MINUTE,r.released_at,'CODE',r.user_id
FROM demo_slots d JOIN reservation r ON r.reservation_no=d.booking_no
WHERE d.outcome='COMPLETED';

-- One example for each stage of the review workflow.
INSERT INTO violation(reservation_id,occurred_at,status,appeal_status)
SELECT r.id,r.checkin_deadline,
       ELT(d.days_ago,'CANDIDATE','CANDIDATE','CANDIDATE','CONFIRMED','CONFIRMED','REVOKED'),
       ELT(d.days_ago,'NONE','PENDING','SUPPLEMENT','RESOLVED','NONE','RESOLVED')
FROM demo_slots d JOIN reservation r ON r.reservation_no=d.booking_no
WHERE d.outcome='NO_SHOW' ORDER BY r.start_at;

INSERT INTO violation_event(violation_id,action,operator_id,reason,created_at)
SELECT v.id,e.action,CASE e.actor WHEN 'student' THEN r.user_id WHEN 'admin' THEN @admin_id END,
       e.reason,v.occurred_at + INTERVAL e.minutes_later MINUTE
FROM demo_slots d JOIN reservation r ON r.reservation_no=d.booking_no
JOIN violation v ON v.reservation_id=r.id
JOIN (
    SELECT 0 day_no,0 minutes_later,'CREATE_CANDIDATE' action,NULL actor,NULL reason
    UNION ALL SELECT 2,10,'APPEAL','student','进门时签到屏未亮，请核对门禁记录。'
    UNION ALL SELECT 3,10,'APPEAL','student','临时参加课程答疑，未能及时取消。'
    UNION ALL SELECT 3,30,'SUPPLEMENT','admin','请补充课程答疑通知和时间。'
    UNION ALL SELECT 4,10,'APPEAL','student','记错了预约时间，申请撤销。'
    UNION ALL SELECT 4,30,'KEEP','admin','核实未到场，维持违约记录。'
    UNION ALL SELECT 5,30,'CONFIRM','admin','已核实未按时到场。'
    UNION ALL SELECT 6,10,'APPEAL','student','设备故障，已在值班台登记。'
    UNION ALL SELECT 6,30,'REVOKE','admin','值班记录证实已到场，撤销违约。'
) e ON e.day_no=0 OR e.day_no=d.days_ago
ORDER BY v.occurred_at,e.minutes_later;

-- Backfill earlier demo installations too. Only the two named students and
-- the exact seed booking numbers are eligible, even when @load_demo is false.
INSERT INTO audit_log(operator_id,action,target_type,target_id,result,reason,trace_id,created_at)
WITH seeded AS (
    SELECT r.*
    FROM reservation r JOIN user_account u ON u.id=r.user_id
    WHERE u.account IN ('demo.student','demo.peer') AND u.role='STUDENT'
      AND (r.reservation_no REGEXP '^DEMO-H-[1-6]-[0-5]$'
           OR r.reservation_no IN ('DEMO-ARRIVAL','DEMO-NEXT'))
), history AS (
    SELECT * FROM seeded WHERE reservation_no LIKE 'DEMO-H-%'
), operations AS (
    SELECT user_id AS actor,'CREATE' AS action,'reservation' AS kind,id AS target,
           '创建预约' AS reason,reservation_no,created_at AS happened
    FROM seeded
    UNION ALL
    SELECT user_id,'CANCEL','reservation',id,'取消预约',reservation_no,released_at
    FROM history WHERE status='CANCELLED'
    UNION ALL
    SELECT c.operator_id,'CHECK_IN','RESERVATION',r.id,'现场签到',r.reservation_no,c.checked_in_at
    FROM history r JOIN check_in c ON c.reservation_id=r.id WHERE c.method='CODE'
    UNION ALL
    SELECT r.user_id,'CHECK_OUT','RESERVATION',r.id,'签退',r.reservation_no,c.checked_out_at
    FROM history r JOIN check_in c ON c.reservation_id=r.id WHERE c.checked_out_at IS NOT NULL
    UNION ALL
    -- Match the seeded appeals and reviews only. Later user actions have their own audit trail.
    SELECT e.operator_id,e.action,'VIOLATION',v.id,e.reason,r.reservation_no,e.created_at
    FROM history r JOIN violation v ON v.reservation_id=r.id
    JOIN violation_event e ON e.violation_id=v.id
    WHERE (e.action='APPEAL' AND e.created_at=v.occurred_at + INTERVAL 10 MINUTE)
       OR (e.action IN ('SUPPLEMENT','KEEP','CONFIRM','REVOKE')
           AND e.created_at=v.occurred_at + INTERVAL 30 MINUTE)
)
SELECT o.actor,o.action,o.kind,o.target,'SUCCESS',o.reason,
       CONCAT(o.reservation_no,'-',o.action),o.happened
FROM operations o
LEFT JOIN audit_log a ON a.target_type=o.kind AND a.target_id=o.target AND a.action=o.action
WHERE a.id IS NULL AND o.happened >= NOW() - INTERVAL 180 DAY
ORDER BY o.happened,o.target;
SET @audit_added = ROW_COUNT();

DROP TEMPORARY TABLE demo_slots,demo_rooms;
COMMIT;
SELECT IF(@load_demo,CONCAT('已创建 2 名演示学生、38 笔预约及签到、违约和申诉记录。签到演示时间为 ',CONVERT(@arrival USING utf8mb4)),
          '已有预约或演示账号，或场地与演示布局不匹配，未写入演示记录。');
SELECT CONCAT('已补录 ',@audit_added,' 条演示审计日志。');
