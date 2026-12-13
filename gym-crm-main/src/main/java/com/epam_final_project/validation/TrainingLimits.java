package com.epam_final_project.validation;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Bounds of a new training: duration 1..{@code app.training.max-duration-minutes} (default 600) and date
 * from 2000-01-01 to today + {@code app.training.max-days-ahead} days (default 365). Used by the request
 * DTO's constraints ({@link ValidTrainingDuration}, {@link ValidTrainingDate}) and again by the service.
 */
@Component
public class TrainingLimits {

    public static final int MIN_DURATION_MINUTES = 1;
    public static final LocalDate EARLIEST_DATE = LocalDate.of(2000, 1, 1);
    /** Length of {@code trainings.training_name}. */
    public static final int MAX_NAME_LENGTH = 255;

    static final int DEFAULT_MAX_DURATION_MINUTES = 600;
    static final int DEFAULT_MAX_DAYS_AHEAD = 365;

    private final int maxDurationMinutes;
    private final int maxDaysAhead;
    private final Clock clock;

    @Autowired
    public TrainingLimits(
            @Value("${app.training.max-duration-minutes:" + DEFAULT_MAX_DURATION_MINUTES + "}") int maxDurationMinutes,
            @Value("${app.training.max-days-ahead:" + DEFAULT_MAX_DAYS_AHEAD + "}") int maxDaysAhead
    ) {
        this(maxDurationMinutes, maxDaysAhead, Clock.systemDefaultZone());
    }

    public TrainingLimits(int maxDurationMinutes, int maxDaysAhead, Clock clock) {
        if (maxDurationMinutes < MIN_DURATION_MINUTES) {
            throw new IllegalArgumentException("app.training.max-duration-minutes must be at least "
                    + MIN_DURATION_MINUTES);
        }
        if (maxDaysAhead < 0) {
            throw new IllegalArgumentException("app.training.max-days-ahead must not be negative");
        }
        this.maxDurationMinutes = maxDurationMinutes;
        this.maxDaysAhead = maxDaysAhead;
        this.clock = clock;
    }

    /** The limits with the default values, for code running outside Spring. */
    public static TrainingLimits defaults() {
        return new TrainingLimits(DEFAULT_MAX_DURATION_MINUTES, DEFAULT_MAX_DAYS_AHEAD, Clock.systemDefaultZone());
    }

    public boolean isDurationAllowed(int durationMinutes) {
        return durationMinutes >= MIN_DURATION_MINUTES && durationMinutes <= maxDurationMinutes;
    }

    public boolean isDateAllowed(LocalDate date) {
        return !date.isBefore(EARLIEST_DATE) && !date.isAfter(latestDate());
    }

    public LocalDate latestDate() {
        return LocalDate.now(clock).plusDays(maxDaysAhead);
    }

    public String durationMessage() {
        return "Training duration must be between " + MIN_DURATION_MINUTES + " and " + maxDurationMinutes
                + " minutes";
    }

    public String dateMessage() {
        return "Training date must be between " + EARLIEST_DATE + " and " + latestDate();
    }
}
