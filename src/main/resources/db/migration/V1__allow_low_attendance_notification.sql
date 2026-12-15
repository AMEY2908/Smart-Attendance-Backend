-- Existing installations: repair the enum constraint before Hibernate starts.
-- Empty installations: Hibernate creates the table from the current enum.
DO $$
BEGIN
    IF to_regclass('public.notifications') IS NOT NULL THEN
        ALTER TABLE public.notifications DROP CONSTRAINT IF EXISTS notifications_type_check;
        ALTER TABLE public.notifications ADD CONSTRAINT notifications_type_check
            CHECK (type IN ('ATTENDANCE_MARKED', 'ATTENDANCE_MISSED', 'QR_GENERATED', 'SESSION_EXPIRING', 'LOW_ATTENDANCE', 'GENERAL'));
    END IF;
END $$;
