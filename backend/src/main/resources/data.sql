-- Rate cards (DESIGN.md §4.1)
INSERT INTO rate_card (vehicle_type, grace_minutes, hourly_rate, daily_max) VALUES
    ('MOTORCYCLE', 15, 20.00, 150.00),
    ('CAR',        15, 40.00, 300.00),
    ('BUS',        15, 100.00, 800.00)
ON CONFLICT (vehicle_type) DO NOTHING;

-- Single lot
INSERT INTO parking_lot (name)
SELECT 'Main Lot'
WHERE NOT EXISTS (SELECT 1 FROM parking_lot WHERE name = 'Main Lot');

-- Floors 1-3
INSERT INTO parking_floor (lot_id, floor_number)
SELECT l.id, f.floor_number
FROM parking_lot l
CROSS JOIN (VALUES (1), (2), (3)) AS f(floor_number)
WHERE l.name = 'Main Lot'
ON CONFLICT (lot_id, floor_number) DO NOTHING;

-- Spots per floor: 2 MOTORCYCLE, 6 COMPACT, 2 LARGE
INSERT INTO parking_spot (floor_id, spot_number, spot_type, status, version)
SELECT pf.id,
       st.prefix || '-' || pf.floor_number || LPAD(st.seq::text, 2, '0'),
       st.spot_type,
       'AVAILABLE',
       0
FROM parking_floor pf
JOIN parking_lot pl ON pf.lot_id = pl.id
CROSS JOIN (VALUES
    ('M', 'MOTORCYCLE', 1), ('M', 'MOTORCYCLE', 2),
    ('C', 'COMPACT', 1), ('C', 'COMPACT', 2), ('C', 'COMPACT', 3),
    ('C', 'COMPACT', 4), ('C', 'COMPACT', 5), ('C', 'COMPACT', 6),
    ('L', 'LARGE', 1), ('L', 'LARGE', 2)
) AS st(prefix, spot_type, seq)
WHERE pl.name = 'Main Lot'
ON CONFLICT (floor_id, spot_number) DO NOTHING;

-- Backfill: earlier seed runs (before the version column was included above) left version NULL,
-- which breaks Hibernate's optimistic-lock increment (NPE on first update).
UPDATE parking_spot SET version = 0 WHERE version IS NULL;
