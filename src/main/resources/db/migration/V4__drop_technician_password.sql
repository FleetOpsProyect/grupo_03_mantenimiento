-- V4: technician credentials are managed by Cognito. The technician is linked to its Cognito user
-- through the custom:technician_id attribute, so the service no longer stores passwords.

ALTER TABLE technician
    DROP COLUMN IF EXISTS password;
