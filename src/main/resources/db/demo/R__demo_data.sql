-- Demo data, loaded only with the "demo" profile. Re-runs whenever this file changes,
-- so every statement must be idempotent.
--
-- Accounts:
--   admin@booking.local    / Admin123!     (ADMIN)
--   anna@booking.local     / Staff123!     (STAFF)
--   mark@booking.local     / Staff123!     (STAFF)
--   customer@booking.local / Customer123!  (CUSTOMER)

INSERT INTO users (email, password_hash, full_name, role)
VALUES ('admin@booking.local',
        '{bcrypt}$2a$10$6xlvM0alKS9CJEuHMJ/K3u/aewU8hMRGJeRlQb0xLYdVfywUFcrR6',
        'Demo Admin', 'ADMIN'),
       ('anna@booking.local',
        '{bcrypt}$2a$10$TOtLhqrgcSTliLD1crzC8.ZeYRYE9P0VpLSOAMlVT64OPesI.mvsG',
        'Anna Novak', 'STAFF'),
       ('mark@booking.local',
        '{bcrypt}$2a$10$TOtLhqrgcSTliLD1crzC8.ZeYRYE9P0VpLSOAMlVT64OPesI.mvsG',
        'Mark Ellis', 'STAFF'),
       ('customer@booking.local',
        '{bcrypt}$2a$10$oJSvOQ9JKNbsS5Vd0L0.suFpUkzb3YhOB/a8IhkPh27a33q0QygfC',
        'Demo Customer', 'CUSTOMER')
ON CONFLICT (email) DO NOTHING;

INSERT INTO service_offerings (name, description, duration_minutes, price)
VALUES ('Haircut', 'Wash, cut and style.', 45, 30.00),
       ('Beard trim', 'Shape and trim with hot towel finish.', 20, 15.00),
       ('Hair coloring', 'Full color with consultation.', 90, 70.00)
ON CONFLICT DO NOTHING;

INSERT INTO staff_members (user_id)
SELECT id
FROM users
WHERE email IN ('anna@booking.local', 'mark@booking.local')
ON CONFLICT (user_id) DO NOTHING;

-- Anna: haircut and coloring. Mark: haircut and beard trim.
INSERT INTO staff_services (staff_id, service_id)
SELECT s.id, o.id
FROM staff_members s
         JOIN users u ON u.id = s.user_id
         JOIN service_offerings o ON
    (u.email = 'anna@booking.local' AND o.name IN ('Haircut', 'Hair coloring'))
        OR (u.email = 'mark@booking.local' AND o.name IN ('Haircut', 'Beard trim'))
ON CONFLICT DO NOTHING;

-- Anna works Monday to Friday 09:00-17:00, Mark Tuesday to Saturday 11:00-19:00.
INSERT INTO working_hours (staff_id, day_of_week, start_time, end_time)
SELECT s.id, d.day, d.start_time, d.end_time
FROM staff_members s
         JOIN users u ON u.id = s.user_id
         JOIN (VALUES ('anna@booking.local', 'MONDAY', TIME '09:00', TIME '17:00'),
                      ('anna@booking.local', 'TUESDAY', TIME '09:00', TIME '17:00'),
                      ('anna@booking.local', 'WEDNESDAY', TIME '09:00', TIME '17:00'),
                      ('anna@booking.local', 'THURSDAY', TIME '09:00', TIME '17:00'),
                      ('anna@booking.local', 'FRIDAY', TIME '09:00', TIME '17:00'),
                      ('mark@booking.local', 'TUESDAY', TIME '11:00', TIME '19:00'),
                      ('mark@booking.local', 'WEDNESDAY', TIME '11:00', TIME '19:00'),
                      ('mark@booking.local', 'THURSDAY', TIME '11:00', TIME '19:00'),
                      ('mark@booking.local', 'FRIDAY', TIME '11:00', TIME '19:00'),
                      ('mark@booking.local', 'SATURDAY', TIME '11:00', TIME '19:00'))
    AS d (email, day, start_time, end_time) ON d.email = u.email
ON CONFLICT (staff_id, day_of_week) DO NOTHING;
