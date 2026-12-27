package com.smartattendance.backend.service;

import com.smartattendance.backend.dto.AttendanceRecordDto;
import com.smartattendance.backend.dto.AttendanceStatsDto;
import com.smartattendance.backend.dto.ManualAttendanceRequest;
import com.smartattendance.backend.exception.ResourceNotFoundException;
import com.smartattendance.backend.model.AttendanceStatus;
import com.smartattendance.backend.model.Course;
import com.smartattendance.backend.model.Enrollment;
import com.smartattendance.backend.model.User;
import com.smartattendance.backend.repository.AttendanceRecordRepository;
import com.smartattendance.backend.repository.EnrollmentRepository;
import com.smartattendance.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceService {

    private final org.springframework.jdbc.core.JdbcTemplate db;

    private long[] score(long student,long course) {
        return db.queryForObject("select attended,total,minimum from student_rates where student_id=? and course_id=?",
            (r,i)->new long[]{r.getLong(1),r.getLong(2),r.getLong(3)},student,course);
    }
    private long[] dayScore(long course,java.time.LocalDate date) {
        return db.queryForObject("select count(*) filter(where credit),count(*) from scored where course_id=? and held::date=?",
             (r,i)->new long[]{r.getLong(1),r.getLong(2)},course,date);
    }

    private final AttendanceRecordRepository attendanceRecordRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final com.smartattendance.backend.repository.LectureSessionRepository lectureSessions;
    private final EmailService emailService;

    @org.springframework.transaction.annotation.Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public com.smartattendance.backend.dto.CourseStatsDto getCourseStats(Long courseId) {
        var today = java.time.LocalDate.now();
        var start = today.minusDays(6);
        var sessions = lectureSessions.findByCourseIdAndOpenedAtGreaterThanEqualAndOpenedAtLessThanOrderByOpenedAtDescIdDesc(courseId, start.atStartOfDay(), today.plusDays(1).atStartOfDay());
        var ids = sessions.stream().map(s -> s.getId()).toList();
        var rows = ids.isEmpty() ? java.util.List.<com.smartattendance.backend.model.AttendanceRecord>of() : attendanceRecordRepository.findByLectureSessionIdIn(ids);
        var enrolled = enrollmentRepository.findByCourseId(courseId).stream().map(e -> e.getStudent().getId()).collect(java.util.stream.Collectors.toSet());
        var latest = sessions.stream().filter(s -> s.getOpenedAt().toLocalDate().equals(today)).findFirst().orElse(null);
        var current = rows.stream().filter(r -> latest != null && r.getLectureSession().getId().equals(latest.getId())).toList();
        long present = current.stream().filter(r -> r.getStatus() == AttendanceStatus.PRESENT).count();
        long absent = current.stream().filter(r -> r.getStatus() == AttendanceStatus.ABSENT).count();
        long late = current.stream().filter(r -> r.getStatus() == AttendanceStatus.LATE).count();
        long markedEnrolled = current.stream().map(r -> r.getStudent().getId()).filter(enrolled::contains).distinct().count();
        boolean open = latest != null && latest.getClosedAt() == null;
        var weekly = new java.util.ArrayList<com.smartattendance.backend.dto.CourseStatsDto.DayStats>();
        for (int i = 0; i < 7; i++) {
            var day = start.plusDays(i);
            var counts=dayScore(courseId,day);
            weekly.add(new com.smartattendance.backend.dto.CourseStatsDto.DayStats(day.toString(), counts[0], counts[1], rate(counts[0], counts[1])));
        }
        var last=latest==null || open? null : db.queryForObject("select count(*) filter(where credit),count(*) from scored where lecture_session_id=?",
            (r,i)->rate(r.getLong(1),r.getLong(2)),latest.getId());
        return new com.smartattendance.backend.dto.CourseStatsDto(enrolled.size(), today.toString(), latest == null ? null : latest.getId(), open, present, absent, late, latest == null || !open ? 0 : enrolled.size() - markedEnrolled, last, weekly);
    }

    private Double rate(long attended, long total) {
        return total == 0 ? null : Math.round(attended * 1000.0 / total) / 10.0;
    }

    private final NotificationService notificationService;

    public List<AttendanceRecordDto> getHistory(Long studentId) {
        return attendanceRecordRepository.findByStudentIdOrderByMarkedAtDesc(studentId).stream()
                .map(AttendanceRecordDto::fromEntity)
                .toList();
    }

    public List<AttendanceRecordDto> getCourseAttendance(Long courseId) {
        return attendanceRecordRepository.findByCourseIdOrderByMarkedAtDesc(courseId).stream()
                .map(AttendanceRecordDto::fromEntity)
                .toList();
    }

    @org.springframework.transaction.annotation.Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public AttendanceStatsDto getStudentStats(Long studentId) {
        List<Enrollment> enrollments = enrollmentRepository.findByStudentId(studentId);

        List<AttendanceStatsDto.CourseAttendanceDto> perCourse = new ArrayList<>();
        long totalAttended = 0;
        long totalSessions = 0;

        for (Enrollment e : enrollments) {
            Course course = e.getCourse();
            if(course.isArchived()) continue;
            var scores=score(studentId,course.getId());
            long attended=scores[0],total=scores[1];
            double pct = total == 0 ? 0.0 : (attended * 100.0) / total;

            perCourse.add(AttendanceStatsDto.CourseAttendanceDto.builder()
                    .courseName(course.getName()).minimum((int)scores[2])
                    .attended(attended)
                    .total(total)
                    .percentage(Math.round(pct * 10) / 10.0)
                    .build());

            totalAttended += attended;
            totalSessions += total;
        }

        double overall = totalSessions == 0 ? 0.0 : (totalAttended * 100.0) / totalSessions;

        return AttendanceStatsDto.builder()
                .totalSessions(totalSessions)
                .presentCount(totalAttended)
                .absentCount(totalSessions - totalAttended)
                .overallPercentage(Math.round(overall * 10) / 10.0)
                .perCourse(perCourse)
                .build();
    }

    private final com.smartattendance.backend.security.AccessGuard guard;
    @org.springframework.transaction.annotation.Transactional
    public AttendanceRecordDto updateStatus(Long recordId, ManualAttendanceRequest request) {
        // Lock before loading, so a change made while waiting is never mistaken for the current value.
        var locked=db.queryForList("select a.status from attendance_records a join courses c on c.id=a.course_id where a.id=? and not c.archived for update of a,c",String.class,recordId);
        if(locked.isEmpty()) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"Course archived");
        var before=locked.getFirst();
        var record = attendanceRecordRepository.findById(recordId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance record not found"));
        db.update("insert into campus_log(actor,event,detail) values(?,?,?)",guard.current().getId(),"Attendance edited",
            "Record "+recordId+" • "+before+" → "+request.getStatus());
        record.setStatus(request.getStatus());
        attendanceRecordRepository.save(record);
        return AttendanceRecordDto.fromEntity(record);
    }

    public byte[] exportCsv(Long courseId) {
        var records = attendanceRecordRepository.findByCourseIdOrderByMarkedAtDesc(courseId);

        StringBuilder sb = new StringBuilder();
        sb.append("Student Name,Roll Number,Course,Status,Date & Time\n");

        for (var r : records) {
            sb.append(escapeCsv(r.getStudent().getName())).append(",")
              .append(escapeCsv(r.getStudent().getRollNumber())).append(",")
              .append(escapeCsv(r.getCourse().getName())).append(",")
              .append(r.getStatus().name()).append(",")
              .append(r.getMarkedAt().toString()).append("\n");
        }

        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public void checkAndNotifyLowAttendance(User student, Course course) {
        if(course.isArchived()) return;
        var scores=score(student.getId(),course.getId());
        long attended=scores[0],total=scores[1];
        int target=(int)scores[2];
        if (total == 0) return;

        double percentage = (attended * 100.0) / total;

        if (percentage < target && !notificationService.recentlyWarned(student, course)) {
            double rounded = Math.round(percentage * 10) / 10.0;

            if (student.getEmail() != null && !student.getEmail().isBlank()) {
                String email = student.getEmail();
                String name = student.getName();
                String courseName = course.getName();
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() {
                            try { emailService.sendLowAttendanceWarning(email, name, courseName, rounded,target); }
                            catch (RuntimeException ex) { log.warn("Could not dispatch low attendance email"); }
                        }
                    });
            }

            notificationService.notifyLowAttendance(student, course, rounded,target);
        }
    }

    private String escapeCsv(String value) {
        if (value == null) return "";
        if (value.stripLeading().matches("(?s)^[=+@-].*")) value = "'" + value;
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
