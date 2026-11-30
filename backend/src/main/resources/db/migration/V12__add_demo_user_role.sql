-- Add ROLE_DEMO to app_users role check constraint for restricted evaluator demo accounts.
ALTER TABLE app_users DROP CONSTRAINT chk_app_users_role;
ALTER TABLE app_users
    ADD CONSTRAINT chk_app_users_role CHECK (role IN ('ROLE_ADMIN', 'ROLE_REVIEWER', 'ROLE_DEMO'));
