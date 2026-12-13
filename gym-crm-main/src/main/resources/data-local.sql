-- Use DELETE for H2 compatibility (TRUNCATE with RESTART IDENTITY CASCADE not supported in H2)
DELETE FROM training_types;

INSERT INTO training_types (id, training_type_name) VALUES (1, 'Functional Training');
INSERT INTO training_types (id, training_type_name) VALUES (2, 'Mobility Training');
INSERT INTO training_types (id, training_type_name) VALUES (3, 'Strength Training');
INSERT INTO training_types (id, training_type_name) VALUES (4, 'Balance Training');
INSERT INTO training_types (id, training_type_name) VALUES (5, 'Stretching');
INSERT INTO training_types (id, training_type_name) VALUES (6, 'Agility Training');