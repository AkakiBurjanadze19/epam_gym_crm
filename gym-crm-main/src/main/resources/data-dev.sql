-- Seed the fixed list of training types. Runs on every startup (spring.sql.init.mode=always),
-- so it must be idempotent: never TRUNCATE/DELETE here. trainers and trainings reference
-- training_types, and a TRUNCATE ... CASCADE would wipe them on every restart.
INSERT INTO training_types (id, training_type_name) VALUES (1, 'Functional Training') ON CONFLICT (id) DO NOTHING;
INSERT INTO training_types (id, training_type_name) VALUES (2, 'Mobility Training') ON CONFLICT (id) DO NOTHING;
INSERT INTO training_types (id, training_type_name) VALUES (3, 'Strength Training') ON CONFLICT (id) DO NOTHING;
INSERT INTO training_types (id, training_type_name) VALUES (4, 'Balance Training') ON CONFLICT (id) DO NOTHING;
INSERT INTO training_types (id, training_type_name) VALUES (5, 'Stretching') ON CONFLICT (id) DO NOTHING;
INSERT INTO training_types (id, training_type_name) VALUES (6, 'Agility Training') ON CONFLICT (id) DO NOTHING;
