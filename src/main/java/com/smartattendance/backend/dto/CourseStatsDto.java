package com.smartattendance.backend.dto;
import java.util.List;
public record CourseStatsDto(long enrolledStudents, String date, Long sessionId,
    boolean sessionOpen, long present, long absent, long late, long unmarked,
    Double percentage, List<DayStats> weekly) {
    public record DayStats(String date, long present, long total, Double percentage) {}
}
