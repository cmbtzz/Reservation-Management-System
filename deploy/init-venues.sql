-- Load the course layout only into an empty room catalogue.
SET time_zone = '+08:00';
START TRANSACTION;
SET @load_venues = NOT EXISTS (SELECT 1 FROM study_room);
SET @since = CURRENT_DATE - INTERVAL 7 DAY;

CREATE TEMPORARY TABLE seed_rooms (
    seq INT PRIMARY KEY, building_name VARCHAR(80), room_name VARCHAR(80),
    floor_no VARCHAR(20), location VARCHAR(160), capacity INT
) DEFAULT CHARSET=utf8mb4;
INSERT INTO seed_rooms VALUES
    (1,'图书馆','101 自习室','1F','一层东侧，服务台旁',60),
    (2,'图书馆','201 自习室','2F','二层西侧，阅览区旁',60),
    (3,'第一教学楼','101 东侧自习室','1F','一层东侧',40),
    (4,'第一教学楼','102 西侧自习室','1F','一层西侧',40),
    (5,'第二教学楼','201 东侧自习室','2F','二层东侧',30),
    (6,'第二教学楼','202 西侧自习室','2F','二层西侧',30);

INSERT INTO building(name)
SELECT t.building_name FROM seed_rooms t
WHERE @load_venues AND NOT EXISTS (SELECT 1 FROM building b WHERE b.name=t.building_name AND b.deleted_at IS NULL)
GROUP BY t.building_name ORDER BY MIN(t.seq);

INSERT INTO study_room(building_id,name,floor,location)
SELECT b.id,t.room_name,t.floor_no,t.location
FROM seed_rooms t JOIN building b ON b.name=t.building_name AND b.deleted_at IS NULL
WHERE @load_venues ORDER BY t.seq;

INSERT INTO opening_rule(room_id,weekday,start_time,end_time,valid_from)
SELECT r.id,d.n,'07:00','22:00',@since FROM study_room r
CROSS JOIN (SELECT 1 n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
            UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7) d
WHERE @load_venues ORDER BY r.id,d.n;

-- Ten seats per row. Reserve the last seat of each room for maintenance.
INSERT INTO seat(room_id,seat_no,attributes,status)
WITH RECURSIVE numbers(n) AS (
    SELECT 1 UNION ALL SELECT n+1 FROM numbers WHERE n<60
)
SELECT r.id, CONCAT(CHAR(65 + ((n-1) DIV 10)),LPAD(1+MOD(n-1,10),2,'0')),
       CASE MOD(n,10)
           WHEN 1 THEN JSON_ARRAY('靠窗','电源')
           WHEN 2 THEN JSON_ARRAY('靠窗')
           WHEN 3 THEN JSON_ARRAY('电源')
           WHEN 4 THEN JSON_ARRAY('安静区','电源')
           WHEN 5 THEN JSON_ARRAY('安静区')
           ELSE JSON_ARRAY()
       END,
       IF(n=t.capacity,'MAINTENANCE','AVAILABLE')
FROM seed_rooms t JOIN building b ON b.name=t.building_name AND b.deleted_at IS NULL
JOIN study_room r ON r.building_id=b.id AND r.name=t.room_name
JOIN numbers ON n<=t.capacity
WHERE @load_venues ORDER BY t.seq,n;

INSERT INTO seat_availability_period(seat_id,available_from)
SELECT id,@since FROM seat WHERE @load_venues AND status='AVAILABLE';
DROP TEMPORARY TABLE seed_rooms;
COMMIT;
SELECT IF(@load_venues,'已初始化 6 间自习室、260 个座位和每周开放时段。','已有自习室，保留现有场地配置。');
