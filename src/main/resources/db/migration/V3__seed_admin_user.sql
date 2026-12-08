-- Development admin account. Password: Admin@12345 (BCrypt hash below).
-- Change the password (or remove this user) before running anywhere public.
INSERT INTO users (email, password_hash, full_name, role, created_at, updated_at)
VALUES ('admin@hardwarestore.local',
        '$2a$10$MBsx5WbYAXLjDcfnTZgG1uEwRwcZ04cRA3aNYXmMKGuLReX17ET4y',
        'Store Admin',
        'ADMIN',
        NOW(),
        NOW());
