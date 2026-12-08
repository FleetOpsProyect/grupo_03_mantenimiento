-- V5: snapshot of the vehicle plate taken from the Vehicles service when the order is created.
-- It travels in the maintenance completed event for notifications. Older orders keep it null.

ALTER TABLE maintenance_order
    ADD COLUMN IF NOT EXISTS vehicle_plate VARCHAR(20);
