package com.epam_final_project.validation;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrainingLimitsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
    private static final Clock CLOCK = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    @Test
    void configuredLimits_shouldApply() {
        TrainingLimits limits = new TrainingLimits(90, 30, CLOCK);

        assertTrue(limits.isDurationAllowed(1));
        assertTrue(limits.isDurationAllowed(90));
        assertFalse(limits.isDurationAllowed(0));
        assertFalse(limits.isDurationAllowed(91));
        assertTrue(limits.isDateAllowed(LocalDate.of(2000, 1, 1)));
        assertTrue(limits.isDateAllowed(TODAY.plusDays(30)));
        assertFalse(limits.isDateAllowed(LocalDate.of(1999, 12, 31)));
        assertFalse(limits.isDateAllowed(TODAY.plusDays(31)));
        assertEquals("Training duration must be between 1 and 90 minutes", limits.durationMessage());
        assertEquals("Training date must be between 2000-01-01 and 2026-07-15", limits.dateMessage());
    }

    @Test
    void invalidConfiguration_shouldFailFast() {
        assertThrows(IllegalArgumentException.class, () -> new TrainingLimits(0, 365, CLOCK));
        assertThrows(IllegalArgumentException.class, () -> new TrainingLimits(600, -1, CLOCK));
    }

    @Test
    void validators_shouldUseTheInjectedLimits() {
        TrainingLimits limits = new TrainingLimits(90, 30, CLOCK);

        assertTrue(new TrainingDurationValidator(limits).isValid(90, null));
        assertTrue(new TrainingDurationValidator(limits).isValid(null, null));
        assertTrue(new TrainingDateValidator(limits).isValid(TODAY.plusDays(30), null));
        assertTrue(new TrainingDateValidator(limits).isValid(null, null));
    }
}
