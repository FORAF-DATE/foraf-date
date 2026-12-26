-- The clinic holds a slot for 3 minutes; an administrator can change it.
UPDATE appointment_settings SET hold_minutes = 3 WHERE id = 1 AND hold_minutes = 5;
