-- Staff are identified by role only.
ALTER TABLE users DROP COLUMN display_name CASCADE;
