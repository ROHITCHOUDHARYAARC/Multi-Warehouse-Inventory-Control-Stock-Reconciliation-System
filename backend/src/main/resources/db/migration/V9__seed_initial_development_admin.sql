-- A fresh local installation needs one account to access the operational UI.
-- This migration deliberately seeds it only when the database has no users, so
-- it never adds or elevates an account in an already-provisioned environment.
DO $$
DECLARE
    initial_admin_id UUID;
    admin_role_id UUID;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM users) THEN
        INSERT INTO users (username, email, password_hash, first_name, last_name, status)
        VALUES (
            'admin',
            'admin@inventory.local',
            crypt('Inventory@2026', gen_salt('bf')),
            'System',
            'Administrator',
            'ACTIVE'
        )
        RETURNING id INTO initial_admin_id;

        SELECT id INTO admin_role_id FROM roles WHERE code = 'ADMIN';
        INSERT INTO user_roles (user_id, role_id)
        VALUES (initial_admin_id, admin_role_id);
    END IF;
END $$;
