package com.epam_final_project.trainerworkload.repository;

import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;
import com.mongodb.client.result.UpdateResult;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.util.Set;

import static org.springframework.data.mongodb.core.query.Criteria.where;

/** Spring Data fragment behind {@link TrainerTrainingSummaryRepositoryCustom}. */
public class TrainerTrainingSummaryRepositoryImpl implements TrainerTrainingSummaryRepositoryCustom {

    private static final Logger log = LoggerFactory.getLogger(TrainerTrainingSummaryRepositoryImpl.class);

    private final MongoTemplate mongoTemplate;
    private final Validator validator;

    public TrainerTrainingSummaryRepositoryImpl(MongoTemplate mongoTemplate, Validator validator) {
        this.mongoTemplate = mongoTemplate;
        this.validator = validator;
    }

    @Override
    public TrainerTrainingSummary create(TrainerTrainingSummary summary) {
        summary.setVersion(0);
        validate(summary);
        long start = System.nanoTime();
        TrainerTrainingSummary inserted = mongoTemplate.insert(summary);
        log.debug("[OPERATION] mongo insert trainer={} id={} ({} ms)", summary.getTrainerUsername(),
                inserted.getId(), elapsedMillis(start));
        return inserted;
    }

    @Override
    public boolean updateByUsername(TrainerTrainingSummary summary) {
        validate(summary);
        long expectedVersion = summary.getVersion();
        Query query = Query.query(where(TrainerTrainingSummary.TRAINER_USERNAME).is(summary.getTrainerUsername())
                .and(TrainerTrainingSummary.VERSION).is(expectedVersion));
        Update update = new Update()
                .set(TrainerTrainingSummary.TRAINER_FIRST_NAME, summary.getTrainerFirstName())
                .set(TrainerTrainingSummary.TRAINER_LAST_NAME, summary.getTrainerLastName())
                .set(TrainerTrainingSummary.TRAINER_STATUS, summary.getTrainerStatus())
                .set(TrainerTrainingSummary.YEARS, summary.getYears())
                .set(TrainerTrainingSummary.TRAININGS, summary.getTrainings())
                .inc(TrainerTrainingSummary.VERSION, 1);

        long start = System.nanoTime();
        UpdateResult result = mongoTemplate.updateFirst(query, update, TrainerTrainingSummary.class);
        boolean updated = result.getMatchedCount() == 1;
        if (updated) {
            summary.setVersion(expectedVersion + 1);
        }
        log.debug("[OPERATION] mongo update by username trainer={} expectedVersion={} matched={} ({} ms)",
                summary.getTrainerUsername(), expectedVersion, updated, elapsedMillis(start));
        return updated;
    }

    private void validate(TrainerTrainingSummary summary) {
        Set<ConstraintViolation<TrainerTrainingSummary>> violations = validator.validate(summary);
        if (!violations.isEmpty()) {
            log.warn("[OPERATION] refused invalid document for trainer {}: {}", summary.getTrainerUsername(),
                    violations.stream().map(v -> v.getPropertyPath() + " " + v.getMessage()).sorted().toList());
            throw new ConstraintViolationException(violations);
        }
    }

    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
