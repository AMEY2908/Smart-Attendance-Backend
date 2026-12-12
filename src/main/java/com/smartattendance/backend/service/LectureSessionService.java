package com.smartattendance.backend.service;
import com.smartattendance.backend.model.*;
import com.smartattendance.backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
@Service @RequiredArgsConstructor
public class LectureSessionService {
 private final LectureSessionRepository sessions;
 private final AttendanceRecordRepository records;
 private final EnrollmentRepository enrollments;
 @Transactional
 public void close(Long id) {
  LectureSession s = sessions.lockById(id).orElseThrow();
  if (s.getClosedAt()!=null) return;
  for (Enrollment e : enrollments.findByCourseId(s.getCourse().getId())) {
   if (!records.existsByStudentIdAndLectureSessionId(e.getStudent().getId(),id)) {
    records.save(AttendanceRecord.builder().student(e.getStudent()).course(s.getCourse())
      .lectureSession(s).status(AttendanceStatus.ABSENT).markedAt(LocalDateTime.now()).build());
   }
  }
  s.setClosedAt(LocalDateTime.now());
 }
}
