-- Allow public showcase field corrections without an authenticated app_users row.
ALTER TABLE invoice_field_corrections
    ALTER COLUMN corrected_by_user_id DROP NOT NULL;
