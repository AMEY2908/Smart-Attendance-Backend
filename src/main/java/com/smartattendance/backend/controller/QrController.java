package com.smartattendance.backend.controller;

import com.smartattendance.backend.dto.GenerateQrRequest;
import com.smartattendance.backend.dto.GenerateQrResponse;
import com.smartattendance.backend.dto.ScanQrRequest;
import com.smartattendance.backend.dto.ScanQrResponse;
import com.smartattendance.backend.service.QrService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/qr")
@RequiredArgsConstructor
public class QrController {

    private final QrService qrService;

    private final com.smartattendance.backend.security.AccessGuard guard;
    private final com.smartattendance.backend.repository.LectureSessionRepository lectures;
    private final com.smartattendance.backend.service.LectureSessionService lectureService;

    @PostMapping("/course/{courseId}/close")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('TEACHER')")
    public void close(@PathVariable Long courseId) {
        guard.teacherCourse(courseId);
        lectures.findFirstByCourseIdAndClosedAtIsNull(courseId).ifPresent(s -> lectureService.close(s.getId()));
    }

    @org.springframework.security.access.prepost.PreAuthorize("hasRole('TEACHER')")
    @GetMapping("/course/{courseId}/active")
    public org.springframework.http.ResponseEntity<GenerateQrResponse> active(@PathVariable Long courseId) {
        return qrService.active(courseId).map(org.springframework.http.ResponseEntity::ok)
            .orElseGet(() -> org.springframework.http.ResponseEntity.noContent().build());
    }

    @PostMapping("/generate")
    public GenerateQrResponse generate(@Valid @RequestBody GenerateQrRequest request) {
        return qrService.generate(request);
    }

    @PostMapping("/scan")
    public ScanQrResponse scan(@Valid @RequestBody ScanQrRequest request) {
        return qrService.scan(request);
    }
}
