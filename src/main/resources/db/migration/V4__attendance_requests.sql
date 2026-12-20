CREATE TABLE attendance_requests (
 id BIGSERIAL PRIMARY KEY,
 record_id BIGINT NOT NULL REFERENCES attendance_records(id),
 student_id BIGINT NOT NULL REFERENCES users(id),
 kind VARCHAR(16) NOT NULL CHECK (kind IN ('CORRECTION','MEDICAL')),
 original_status VARCHAR(16) NOT NULL,
 requested_status VARCHAR(16) NOT NULL,
 reason VARCHAR(400) NOT NULL,
 state VARCHAR(12) NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','APPROVED','REJECTED')),
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 reviewer_id BIGINT REFERENCES users(id),
 reviewed_at TIMESTAMP,
 reply VARCHAR(400)
);
CREATE UNIQUE INDEX one_pending_per_record ON attendance_requests(record_id) WHERE state='PENDING';
CREATE INDEX requests_student ON attendance_requests(student_id,created_at);
