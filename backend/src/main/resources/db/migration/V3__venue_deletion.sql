-- Preserve reservation history. MySQL permits multiple NULL keys for archived names.
ALTER TABLE building
    ADD COLUMN deleted_at DATETIME(6),
    ADD COLUMN active_key TINYINT GENERATED ALWAYS AS (IF(deleted_at IS NULL, 1, NULL)) STORED,
    DROP INDEX name, ADD UNIQUE KEY uq_active_building (name,active_key);

ALTER TABLE study_room
    ADD COLUMN deleted_at DATETIME(6),
    ADD COLUMN active_key TINYINT GENERATED ALWAYS AS (IF(deleted_at IS NULL, 1, NULL)) STORED,
    DROP INDEX building_id, ADD UNIQUE KEY uq_active_room (building_id,name,active_key);

ALTER TABLE seat
    ADD COLUMN deleted_at DATETIME(6),
    ADD COLUMN active_key TINYINT GENERATED ALWAYS AS (IF(deleted_at IS NULL, 1, NULL)) STORED,
    DROP INDEX room_id, ADD UNIQUE KEY uq_active_seat (room_id,seat_no,active_key);
