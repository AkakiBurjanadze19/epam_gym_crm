package com.epam_final_project.trainerworkload.component;

import io.cucumber.java.ParameterType;

import java.time.LocalDate;

/** Gherkin parameter types shared by the step definitions. */
public class ParameterTypes {

    /** {@code added} / {@code deleted} → the notification's action type. */
    @ParameterType("added|deleted")
    public String action(String word) {
        return "added".equals(word) ? "ADD" : "DELETE";
    }

    /** An ISO date such as {@code 2024-01-15}. */
    @ParameterType("\\d{4}-\\d{2}-\\d{2}")
    public LocalDate date(String text) {
        return LocalDate.parse(text);
    }

    /** {@code active} / {@code inactive} → the trainer's status. */
    @ParameterType("active|inactive")
    public Boolean status(String word) {
        return "active".equals(word);
    }
}
