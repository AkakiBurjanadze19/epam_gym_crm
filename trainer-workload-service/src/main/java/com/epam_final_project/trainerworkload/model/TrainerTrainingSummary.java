package com.epam_final_project.trainerworkload.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Trainer's training summary: one MongoDB document per trainer (collection {@value #COLLECTION}).
 * <pre>
 * { trainerUsername, trainerFirstName, trainerLastName, trainerStatus,
 *   years: [ { year, months: [ { month, trainingsSummaryDuration } ] } ],
 *   trainings: { "&lt;trainingId&gt;": "ADD" | "DELETE" },
 *   version }
 * </pre>
 * <ul>
 *   <li>{@code years} and their {@code months} are kept sorted; a month whose duration drops to zero is removed,
 *       and so is a year without months.</li>
 *   <li>{@code trainings} records the last notification applied per training ID. It makes redelivered and
 *       reordered notifications harmless: a second ADD is ignored, a DELETE subtracts only once, and a DELETE
 *       that arrives before its ADD leaves a tombstone so the late ADD is ignored.</li>
 *   <li>{@code version} is incremented by every update ({@code updateByUsername} only writes when it is
 *       unchanged), so concurrent consumers never overwrite each other.</li>
 * </ul>
 * Indexes: unique on {@code trainerUsername} ({@value #USERNAME_INDEX}) and compound on first + last name
 * ({@value #NAME_INDEX}). MongoDB also enforces the shape with a {@code $jsonSchema} validator
 * ({@code TrainerSummarySchema}); Bean Validation checks the same rules before every write.
 */
@Document(collection = TrainerTrainingSummary.COLLECTION)
@CompoundIndex(name = TrainerTrainingSummary.NAME_INDEX, def = "{'trainerFirstName': 1, 'trainerLastName': 1}")
@Getter
@Setter
@NoArgsConstructor
@ToString
public class TrainerTrainingSummary {

    public static final String COLLECTION = "trainer_training_summaries";
    public static final String USERNAME_INDEX = "uk_trainer_username";
    public static final String NAME_INDEX = "idx_trainer_first_last_name";

    public static final String TRAINER_USERNAME = "trainerUsername";
    public static final String TRAINER_FIRST_NAME = "trainerFirstName";
    public static final String TRAINER_LAST_NAME = "trainerLastName";
    public static final String TRAINER_STATUS = "trainerStatus";
    public static final String YEARS = "years";
    public static final String TRAININGS = "trainings";
    public static final String VERSION = "version";

    @Id
    private String id;

    @NotBlank(message = "Trainer username is required")
    @Indexed(name = USERNAME_INDEX, unique = true)
    private String trainerUsername;

    @NotBlank(message = "Trainer first name is required")
    private String trainerFirstName;

    @NotBlank(message = "Trainer last name is required")
    private String trainerLastName;

    /** Trainer status (active or not). */
    @NotNull(message = "Trainer status is required")
    private Boolean trainerStatus;

    @NotNull(message = "Years list is required")
    private List<@NotNull @Valid YearSummary> years = new ArrayList<>();

    /** Training ID (as a string: MongoDB keys are strings) → last notification applied for it. */
    @NotNull(message = "Trainings map is required")
    private Map<@NotNull @Pattern(regexp = "\\d+", message = "Training ID keys must be numeric") String,
            @NotNull TrainingAction> trainings = new HashMap<>();

    /** Optimistic concurrency: number of updates since the document was created. */
    @PositiveOrZero(message = "Version must not be negative")
    private long version;

    /** A new, empty document for the trainer (not stored yet). */
    public static TrainerTrainingSummary newFor(String trainerUsername) {
        TrainerTrainingSummary summary = new TrainerTrainingSummary();
        summary.setTrainerUsername(trainerUsername);
        return summary;
    }

    /** Name and status as of the latest notification. */
    public void updateTrainer(String firstName, String lastName, Boolean status) {
        this.trainerFirstName = firstName;
        this.trainerLastName = lastName;
        this.trainerStatus = status;
    }

    public Optional<TrainingAction> trainingAction(long trainingId) {
        return Optional.ofNullable(trainings.get(Long.toString(trainingId)));
    }

    public void recordTraining(long trainingId, TrainingAction action) {
        trainings.put(Long.toString(trainingId), action);
    }

    /** Current trainings summary duration of the month, 0 when the month isn't present. */
    public int durationOf(int year, int month) {
        return findMonth(year, month).map(MonthSummary::getTrainingsSummaryDuration).orElse(0);
    }

    /**
     * Adds {@code minutes} to the month's trainings summary duration, creating the year and the month (in sorted
     * position) when they don't exist yet.
     *
     * @return the new duration of the month
     */
    public int addDuration(int year, int month, int minutes) {
        if (minutes <= 0) {
            throw new IllegalArgumentException("Training duration must be positive: " + minutes);
        }
        YearSummary yearSummary = findYear(year).orElseGet(() -> {
            YearSummary created = new YearSummary(year, new ArrayList<>());
            years.add(created);
            years.sort(Comparator.comparingInt(YearSummary::getYear));
            return created;
        });
        MonthSummary monthSummary = yearSummary.getMonths().stream()
                .filter(m -> m.getMonth() == month)
                .findFirst()
                .orElseGet(() -> {
                    MonthSummary created = new MonthSummary(month, 0);
                    yearSummary.getMonths().add(created);
                    yearSummary.getMonths().sort(Comparator.comparingInt(MonthSummary::getMonth));
                    return created;
                });
        monthSummary.setTrainingsSummaryDuration(Math.addExact(monthSummary.getTrainingsSummaryDuration(), minutes));
        return monthSummary.getTrainingsSummaryDuration();
    }

    /**
     * Subtracts {@code minutes} from the month's duration, never below zero. A month that reaches zero is removed,
     * and so is its year once it has no months left.
     *
     * @return the new duration of the month (0 when it was removed or never existed)
     */
    public int subtractDuration(int year, int month, int minutes) {
        if (minutes <= 0) {
            throw new IllegalArgumentException("Training duration must be positive: " + minutes);
        }
        Optional<YearSummary> yearSummary = findYear(year);
        if (yearSummary.isEmpty()) {
            return 0;
        }
        Iterator<MonthSummary> months = yearSummary.get().getMonths().iterator();
        while (months.hasNext()) {
            MonthSummary monthSummary = months.next();
            if (monthSummary.getMonth() == month) {
                int remaining = Math.max(0, monthSummary.getTrainingsSummaryDuration() - minutes);
                if (remaining == 0) {
                    months.remove();
                    if (yearSummary.get().getMonths().isEmpty()) {
                        years.removeIf(y -> y.getYear() == year);
                    }
                } else {
                    monthSummary.setTrainingsSummaryDuration(remaining);
                }
                return remaining;
            }
        }
        return 0;
    }

    private Optional<YearSummary> findYear(int year) {
        return years.stream().filter(y -> y.getYear() == year).findFirst();
    }

    private Optional<MonthSummary> findMonth(int year, int month) {
        return findYear(year).flatMap(y -> y.getMonths().stream().filter(m -> m.getMonth() == month).findFirst());
    }
}
