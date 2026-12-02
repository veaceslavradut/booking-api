-- Demo accounts, loaded only with the "demo" profile. Passwords:
--   admin@booking.local    / Admin123!
--   customer@booking.local / Customer123!
INSERT INTO users (email, password_hash, full_name, role)
VALUES ('admin@booking.local',
        '{bcrypt}$2a$10$6xlvM0alKS9CJEuHMJ/K3u/aewU8hMRGJeRlQb0xLYdVfywUFcrR6',
        'Demo Admin', 'ADMIN'),
       ('customer@booking.local',
        '{bcrypt}$2a$10$oJSvOQ9JKNbsS5Vd0L0.suFpUkzb3YhOB/a8IhkPh27a33q0QygfC',
        'Demo Customer', 'CUSTOMER')
ON CONFLICT (email) DO NOTHING;
