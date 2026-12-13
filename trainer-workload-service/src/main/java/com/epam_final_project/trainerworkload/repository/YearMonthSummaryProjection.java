package com.epam_final_project.trainerworkload.repository;

public interface YearMonthSummaryProjection {
    Integer getYear();
    Integer getMonth();
    Integer getTrainingSummaryDuration();
}