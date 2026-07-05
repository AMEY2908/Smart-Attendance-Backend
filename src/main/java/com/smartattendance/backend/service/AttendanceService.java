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

    private static final double LOW_ATTENDANCE_THRESHOLD = 75.0;

    private final AttendanceRecordRepository attendanceRecordRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;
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

    public AttendanceStatsDto getStudentStats(Long studentId) {
        List<Enrollment> enrollments = enrollmentRepository.findByStudentId(studentId);

        List<AttendanceStatsDto.CourseAttendanceDto> perCourse = new ArrayList<>();
        long totalAttended = 0;
        long totalSessions = 0;

        for (Enrollment e : enrollments) {
            Course course = e.getCourse();
            long attended = attendanceRecordRepository.countByStudentIdAndCourseIdAndStatus(
                    studentId, course.getId(), AttendanceStatus.PRESENT);
            long total = attendanceRecordRepository.countByStudentIdAndCourseId(studentId, course.getId());

            double pct = total == 0 ? 0.0 : (attended * 100.0) / total;

            perCourse.add(AttendanceStatsDto.CourseAttendanceDto.builder()
                    .courseName(course.getName())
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

    public AttendanceRecordDto updateStatus(Long recordId, ManualAttendanceRequest request) {
        var record = attendanceRecordRepository.findById(recordId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance record not found"));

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
        long attended = attendanceRecordRepository.countByStudentIdAndCourseIdAndStatus(
                student.getId(), course.getId(), AttendanceStatus.PRESENT);
        long total = attendanceRecordRepository.countByStudentIdAndCourseId(
                student.getId(), course.getId());

        if (total == 0) return;

        double percentage = (attended * 100.0) / total;

        if (percentage < LOW_ATTENDANCE_THRESHOLD) {
            double rounded = Math.round(percentage * 10) / 10.0;
            log.info("Low attendance: student={} course={} pct={}%",
                    student.getEmail(), course.getName(), rounded);

            if (student.getEmail() != null && !student.getEmail().isBlank()) {
                emailService.sendLowAttendanceWarning(
                        student.getEmail(), student.getName(), course.getName(), rounded);
            }

            notificationService.notifyLowAttendance(student, course, rounded);
        }
    }

    private String escapeCsv(String value) {
        if (value == null) return "";
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
