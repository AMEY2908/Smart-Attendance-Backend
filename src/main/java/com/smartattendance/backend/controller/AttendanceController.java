package com.smartattendance.backend.controller;

import com.smartattendance.backend.dto.AttendanceRecordDto;
import com.smartattendance.backend.dto.AttendanceStatsDto;
import com.smartattendance.backend.dto.ManualAttendanceRequest;
import com.smartattendance.backend.service.AttendanceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceController {

    private final com.smartattendance.backend.security.AccessGuard guard;
    private final com.smartattendance.backend.repository.AttendanceRecordRepository records;
    private final AttendanceService attendanceService;

    @GetMapping("/history/{studentId}")
    @PreAuthorize("hasRole('STUDENT') or hasRole('TEACHER')")
    public List<AttendanceRecordDto> getHistory(@PathVariable Long studentId) {
        guard.self(studentId);
        return attendanceService.getHistory(studentId);
    }

    @GetMapping("/course/{courseId}")
    @PreAuthorize("hasRole('TEACHER')")
    public List<AttendanceRecordDto> getCourseAttendance(@PathVariable Long courseId) {
        guard.teacherCourse(courseId);
        return attendanceService.getCourseAttendance(courseId);
    }

    @GetMapping("/stats/{studentId}")
    @PreAuthorize("hasRole('STUDENT') or hasRole('TEACHER')")
    public AttendanceStatsDto getStats(@PathVariable Long studentId) {
        guard.self(studentId);
        return attendanceService.getStudentStats(studentId);
    }

    @GetMapping("/course/{courseId}/stats")
    @PreAuthorize("hasRole('TEACHER')")
    public com.smartattendance.backend.dto.CourseStatsDto getCourseStats(@PathVariable Long courseId) {
        guard.teacherCourse(courseId);
        return attendanceService.getCourseStats(courseId);
    }

    // Teacher: manually mark a student present/absent
    @PatchMapping("/{recordId}/status")
    @PreAuthorize("hasRole('TEACHER')")
    public AttendanceRecordDto updateStatus(
            @PathVariable Long recordId,
            @Valid @RequestBody ManualAttendanceRequest request) {
        guard.teacherCourse(records.findById(recordId).orElseThrow(() -> new org.springframework.security.access.AccessDeniedException("Access denied")).getCourse().getId());
        return attendanceService.updateStatus(recordId, request);
    }

    // Teacher: export course attendance as CSV
    @GetMapping("/course/{courseId}/export")
    @PreAuthorize("hasRole('TEACHER')")
    public ResponseEntity<byte[]> exportCsv(@PathVariable Long courseId) {
        guard.teacherCourse(courseId);
        byte[] csv = attendanceService.exportCsv(courseId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"attendance_" + courseId + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv);
    }
}
