package com.epam_final_project.integration;

import io.cucumber.java.ParameterType;

import java.time.LocalDate;

/** Gherkin parameter types shared by the step definitions. */
public class ParameterTypes {

    /** An ISO date such as {@code 2024-01-15}. */
    @ParameterType("\\d{4}-\\d{2}-\\d{2}")
    public LocalDate date(String text) {
        return LocalDate.parse(text);
    }

    /** A month such as {@code 2024-01}. */
    @ParameterType("\\d{4}-\\d{2}")
    public int[] month(String text) {
        String[] parts = text.split("-");
        return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
    }

    /** {@code active} / {@code inactive} → a trainer's status. */
    @ParameterType("active|inactive")
    public Boolean status(String word) {
        return "active".equals(word);
    }
}
