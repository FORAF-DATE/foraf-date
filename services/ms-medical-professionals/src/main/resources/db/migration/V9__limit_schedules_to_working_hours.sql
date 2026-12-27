-- The clinic attends Monday to Friday, 08:00 to 15:00. Every specialist starts with that whole week and
-- deactivates the days they do not attend; hours off are schedule blocks.
DELETE FROM weekly_schedules;
INSERT INTO weekly_schedules (id, specialist_id, day_of_week, start_time, end_time)
SELECT gen_random_uuid(), specialists.id, day, '08:00', '15:00'
FROM specialists CROSS JOIN generate_series(1, 5) AS day;
