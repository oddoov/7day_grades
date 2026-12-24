CREATE TABLE seven_day_routes (
    id INT PRIMARY KEY,
    revision BIGINT NOT NULL,
    active_route VARCHAR(300) NOT NULL,
    profiles TEXT NOT NULL
);
INSERT INTO seven_day_routes (id, revision, active_route, profiles)
VALUES (1, 0, 'default', '[]');
