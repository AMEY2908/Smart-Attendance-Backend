-- New databases get this constraint from AttendanceRecord. Do not discard existing duplicates.
DO $$
BEGIN
    IF to_regclass('public.attendance_records') IS NOT NULL THEN
        CREATE UNIQUE INDEX IF NOT EXISTS uk_attendance_student_lecture
            ON public.attendance_records(student_id, lecture_session_id);
    END IF;
END $$;
