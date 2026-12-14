-- Business timestamps use Asia/Shanghai local time. All intervals are [start,end).
CREATE TABLE user_account (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 account VARCHAR(64) NOT NULL UNIQUE, password_hash VARCHAR(100) NOT NULL,
 name VARCHAR(80) NOT NULL, contact VARCHAR(128), role ENUM('STUDENT','ADMIN') NOT NULL,
 status ENUM('ACTIVE','DISABLED') NOT NULL DEFAULT 'ACTIVE',
 failed_attempts INT UNSIGNED NOT NULL DEFAULT 0, locked_until DATETIME(6),
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE building (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, name VARCHAR(80) NOT NULL UNIQUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE study_room (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, building_id BIGINT NOT NULL,
 name VARCHAR(80) NOT NULL, floor VARCHAR(20), location VARCHAR(160),
 status ENUM('OPEN','CLOSED') NOT NULL DEFAULT 'OPEN',
 UNIQUE KEY (building_id,name), FOREIGN KEY (building_id) REFERENCES building(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE seat (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, room_id BIGINT NOT NULL,
 seat_no VARCHAR(32) NOT NULL, attributes JSON,
 status ENUM('AVAILABLE','MAINTENANCE') NOT NULL DEFAULT 'AVAILABLE',
 UNIQUE KEY (room_id,seat_no), FOREIGN KEY (room_id) REFERENCES study_room(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Keep immutable past schedule versions when replacing a room's weekday rules.
CREATE TABLE opening_rule (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, room_id BIGINT NOT NULL,
 weekday TINYINT UNSIGNED NOT NULL, start_time TIME NOT NULL, end_time TIME NOT NULL,
 valid_from DATE NOT NULL, valid_until DATE,
 INDEX (room_id,weekday,valid_from), FOREIGN KEY (room_id) REFERENCES study_room(id),
 CHECK (weekday BETWEEN 1 AND 7), CHECK (start_time < end_time),
 CHECK (valid_until IS NULL OR valid_from < valid_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Intersect these periods with opening rules to recover historical seat capacity.
CREATE TABLE seat_availability_period (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, seat_id BIGINT NOT NULL,
 available_from DATETIME(6) NOT NULL, available_until DATETIME(6),
 UNIQUE KEY (seat_id,available_from), FOREIGN KEY (seat_id) REFERENCES seat(id),
 CHECK (available_until IS NULL OR available_from < available_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE reservation (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, reservation_no VARCHAR(48) NOT NULL UNIQUE,
 user_id BIGINT NOT NULL, seat_id BIGINT NOT NULL, start_at DATETIME(6) NOT NULL,
 end_at DATETIME(6) NOT NULL, checkin_deadline DATETIME(6) NOT NULL,
 status ENUM('PENDING','IN_USE','COMPLETED','CANCELLED','NO_SHOW') NOT NULL DEFAULT 'PENDING',
 released_at DATETIME(6), created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 FOREIGN KEY (user_id) REFERENCES user_account(id), FOREIGN KEY (seat_id) REFERENCES seat(id),
 INDEX (user_id,status,start_at,end_at), INDEX (seat_id,status,start_at,end_at),
 INDEX (status,checkin_deadline,id), CHECK (start_at < end_at), CHECK (checkin_deadline > start_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE check_in (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, reservation_id BIGINT NOT NULL UNIQUE,
 checked_in_at DATETIME(6) NOT NULL, checked_out_at DATETIME(6),
 method ENUM('CODE','MANUAL') NOT NULL, operator_id BIGINT,
 FOREIGN KEY (reservation_id) REFERENCES reservation(id),
 FOREIGN KEY (operator_id) REFERENCES user_account(id),
 CHECK (checked_out_at IS NULL OR checked_out_at >= checked_in_at),
 CHECK (method <> 'MANUAL' OR operator_id IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE checkin_code (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, room_id BIGINT NOT NULL,
 code_hash VARCHAR(128) NOT NULL, valid_from DATETIME(6) NOT NULL, valid_until DATETIME(6) NOT NULL,
 FOREIGN KEY (room_id) REFERENCES study_room(id), UNIQUE KEY (room_id,valid_from),
 CHECK (valid_from < valid_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE violation (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, reservation_id BIGINT NOT NULL UNIQUE,
 occurred_at DATETIME(6) NOT NULL, status ENUM('CANDIDATE','CONFIRMED','REVOKED') NOT NULL DEFAULT 'CANDIDATE',
 appeal_status ENUM('NONE','PENDING','SUPPLEMENT','RESOLVED') NOT NULL DEFAULT 'NONE',
 FOREIGN KEY (reservation_id) REFERENCES reservation(id), INDEX(status,occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE violation_event (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, violation_id BIGINT NOT NULL,
 action VARCHAR(32) NOT NULL, operator_id BIGINT, reason VARCHAR(1000),
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY (violation_id) REFERENCES violation(id), FOREIGN KEY (operator_id) REFERENCES user_account(id),
 INDEX (violation_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE audit_log (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, operator_id BIGINT, action VARCHAR(64) NOT NULL,
 target_type VARCHAR(40) NOT NULL, target_id BIGINT, result VARCHAR(32) NOT NULL,
 reason VARCHAR(1000), trace_id VARCHAR(64), created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY (operator_id) REFERENCES user_account(id), INDEX (target_type,target_id,created_at), INDEX (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
