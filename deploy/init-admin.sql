-- Run once after Flyway has created the reservation schema.
-- Set @rms_admin_password_hash to a BCrypt hash in the same MySQL session.
-- A missing or invalid hash aborts the insert. An existing admin is left unchanged.
INSERT INTO user_account (account, password_hash, name, role)
VALUES (
    'admin',
    CASE
        WHEN REGEXP_LIKE(
            @rms_admin_password_hash,
            '^[$]2[aby][$](0[4-9]|[12][0-9]|3[01])[$][./A-Za-z0-9]{53}$',
            'c'
        ) THEN @rms_admin_password_hash
        ELSE NULL
    END,
    '系统管理员',
    'ADMIN'
);
