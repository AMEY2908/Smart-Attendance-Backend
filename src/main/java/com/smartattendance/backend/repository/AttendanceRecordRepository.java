package com.smartattendance.backend.repository;

import com.smartattendance.backend.model.AttendanceRecord;
import com.smartattendance.backend.model.AttendanceStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, Long> {

    List<AttendanceRecord> findByLectureSessionIdIn(List<Long> ids);

    boolean existsByStudentIdAndLectureSessionId(Long studentId, Long lectureSessionId);

    List<AttendanceRecord> findByStudentIdOrderByMarkedAtDesc(Long studentId);

    List<AttendanceRecord> findByCourseIdOrderByMarkedAtDesc(Long courseId);

    List<AttendanceRecord> findByCourseIdAndMarkedAtBetween(Long courseId, LocalDateTime start, LocalDateTime end);

    boolean existsByStudentIdAndCourseIdAndMarkedAtBetween(
            Long studentId, Long courseId, LocalDateTime start, LocalDateTime end);

    long countByStudentIdAndCourseIdAndStatus(Long studentId, Long courseId, AttendanceStatus status);

    long countByStudentIdAndCourseId(Long studentId, Long courseId);
}
