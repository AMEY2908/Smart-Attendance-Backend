package com.smartattendance.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceStatsDto {
    private long totalSessions;
    private long presentCount;
    private long absentCount;
    private double overallPercentage;
    private List<CourseAttendanceDto> perCourse;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CourseAttendanceDto {
        private String courseName;
        private int minimum;
        private long attended;
        private long total;
        private double percentage;
    }
}
