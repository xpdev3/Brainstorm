-- TiltSecret device & vault tracker
-- Two tables, no frameworks: run with SQLite in Termux or psql if you prefer.
--
--   sqlite3 tilt.db < device_vault.sql
--   sqlite3 tilt.db "SELECT * FROM tilt_vault ORDER BY id DESC LIMIT 5;"
--
-- TiltSecret can generate a filled-in copy of this script for you:
--   java -cp out brainstorm.tilt.TiltSecret "MY SECRET" --sql vault.sql --device pixel-7

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS device_profiles (
    device_name TEXT PRIMARY KEY,
    width_px    INTEGER NOT NULL,
    height_px   INTEGER NOT NULL,
    width_mm    REAL NOT NULL,
    height_mm   REAL NOT NULL,
    eye_dist_mm REAL DEFAULT 120.0,
    eye_ht_mm   REAL DEFAULT 35.0
);

CREATE TABLE IF NOT EXISTS tilt_vault (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    device_name TEXT REFERENCES device_profiles(device_name),
    secret_text TEXT NOT NULL,
    theme_mode  TEXT NOT NULL,
    output_file TEXT NOT NULL,
    created_at  TEXT DEFAULT CURRENT_TIMESTAMP
);

-- The billboard height each profile implies, straight from the optics:
--   Vh = eye_ht_mm * height_mm / eye_dist_mm
CREATE VIEW IF NOT EXISTS profile_optics AS
SELECT device_name,
       width_px, height_px, width_mm, height_mm,
       eye_dist_mm, eye_ht_mm,
       ROUND(eye_ht_mm * height_mm / eye_dist_mm, 1)      AS billboard_mm,
       ROUND(eye_ht_mm * height_mm / (eye_dist_mm * width_mm), 3) AS ideal_aspect,
       ROUND(180.0 * ATAN(eye_ht_mm / eye_dist_mm) / 3.14159265358979, 1) AS port_angle_deg
FROM device_profiles;

-- Sample calibration profiles
INSERT OR REPLACE INTO device_profiles
    (device_name, width_px, height_px, width_mm, height_mm, eye_dist_mm, eye_ht_mm)
VALUES ('pixel-7',   1080, 2400, 70.0, 155.0, 120.0, 35.0),
       ('note-12',   1080, 2340, 71.5, 158.0, 110.0, 45.0),
       ('ipad-mini', 1488, 2266, 100.0, 160.0, 140.0, 60.0);

INSERT INTO tilt_vault (device_name, secret_text, theme_mode, output_file)
VALUES ('pixel-7', 'STAY CURIOUS', 'slate', 'tiltsecret_1080x2400_staycurious.bmp');

-- Handy queries
-- newest first
--   SELECT id, device_name, secret_text, theme_mode, created_at FROM tilt_vault ORDER BY id DESC;
-- how many secrets per device
--   SELECT device_name, COUNT(*) AS renders FROM tilt_vault GROUP BY device_name;
-- the optics behind every profile
--   SELECT * FROM profile_optics;
