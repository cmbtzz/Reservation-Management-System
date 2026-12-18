-- Local demo only. Load once after migrating an empty database.
START TRANSACTION;
INSERT INTO user_account(account,password_hash,name,role) VALUES
 ('demo.student','$2b$10$53RJ4egUk3sH3bVVtX3w5.qTOG.Ldf7uNI.mM2Xrd/dWEyQ0.uZUe','演示学生','STUDENT'),
 ('demo.admin','$2b$10$53RJ4egUk3sH3bVVtX3w5.qTOG.Ldf7uNI.mM2Xrd/dWEyQ0.uZUe','演示管理员','ADMIN'),
 ('demo.peer','$2b$10$53RJ4egUk3sH3bVVtX3w5.qTOG.Ldf7uNI.mM2Xrd/dWEyQ0.uZUe','第二位学生','STUDENT');
SET @student_id = (SELECT id FROM user_account WHERE account='demo.student');
SET @peer_id = (SELECT id FROM user_account WHERE account='demo.peer');
INSERT INTO building(id,name) VALUES (1,'图书馆');
INSERT INTO study_room(id,building_id,name,floor) VALUES (1,1,'第一自习室','1F');
INSERT INTO seat(id,room_id,seat_no) VALUES (1,1,'A01'),(2,1,'A02');
INSERT INTO seat_availability_period(seat_id,available_from) VALUES (1,'2026-10-01'),(2,'2026-10-01');
INSERT INTO opening_rule(room_id,weekday,start_time,end_time,valid_from,valid_until)
 VALUES (1,1,'14:00','15:00','2026-11-02','2026-11-03');
INSERT INTO opening_rule(room_id,weekday,start_time,end_time,valid_from)
 SELECT 1,d,'07:00','22:00','2026-11-03' FROM
 (SELECT 1 d UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7) weekdays;
INSERT INTO reservation(id,reservation_no,user_id,seat_id,start_at,end_at,checkin_deadline,status,released_at,created_at) VALUES
 (1,'DEMO-A',@student_id,1,'2026-11-02 14:00','2026-11-02 15:00','2026-11-02 14:15','COMPLETED','2026-11-02 15:00','2026-11-01 12:00'),
 (2,'DEMO-B',@peer_id,2,'2026-11-02 14:00','2026-11-02 15:00','2026-11-02 14:15','NO_SHOW','2026-11-02 14:15','2026-11-01 12:01');
INSERT INTO check_in(reservation_id,checked_in_at,checked_out_at,method) VALUES
 (1,'2026-11-02 14:01','2026-11-02 15:00','CODE');
INSERT INTO violation(id,reservation_id,occurred_at) VALUES (1,2,'2026-11-02 14:15');
INSERT INTO violation_event(violation_id,action,created_at) VALUES (1,'CREATE_CANDIDATE','2026-11-02 14:15');
COMMIT;
