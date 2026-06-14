-- Safety net 1: a spot can have at most ONE active ticket
CREATE UNIQUE INDEX IF NOT EXISTS ux_active_spot
    ON parking_ticket (spot_id) WHERE status = 'ACTIVE';

-- Safety net 2: a vehicle can have at most ONE active ticket (no double check-in)
CREATE UNIQUE INDEX IF NOT EXISTS ux_active_vehicle
    ON parking_ticket (vehicle_id) WHERE status = 'ACTIVE';
