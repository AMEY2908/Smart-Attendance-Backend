package com.smartattendance.backend.service;

import java.util.List;

/** Published when a lecture closes, with the students who were marked absent. */
public record LectureClosedEvent(Long courseId, List<Long> absentStudentIds) {}
