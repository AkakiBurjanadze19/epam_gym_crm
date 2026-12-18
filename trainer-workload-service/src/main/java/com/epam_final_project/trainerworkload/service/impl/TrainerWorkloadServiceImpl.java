package com.epam_final_project.trainerworkload.service.impl;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.dto.response.MonthlySummaryDto;
import com.epam_final_project.trainerworkload.dto.response.TrainerMonthlySummaryResponseDto;
import com.epam_final_project.trainerworkload.dto.response.YearlySummaryDto;
import com.epam_final_project.trainerworkload.exception.WorkloadUpdateConflictException;
import com.epam_final_project.trainerworkload.model.MonthSummary;
import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;
import com.epam_final_project.trainerworkload.model.TrainingAction;
import com.epam_final_project.trainerworkload.model.YearSummary;
import com.epam_final_project.trainerworkload.repository.TrainerTrainingSummaryRepository;
import com.epam_final_project.trainerworkload.service.TrainerWorkloadService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Applies workload notifications to the trainer's training summary document in MongoDB:
 * <ol>
 *   <li>find the trainer's document by username;</li>
 *   <li>if there is none, start a new one (year and month taken from the training date);</li>
 *   <li>find the training's year/month and add the training duration to its trainings summary duration
 *       (DELETE: subtract it);</li>
 *   <li>save the document.</li>
 * </ol>
 * The document remembers the last action per training ID, so a redelivered or reordered notification changes
 * nothing twice. Several consumers may update the same trainer at once: a write only succeeds if the document is
 * unchanged since it was read (version check, unique username on insert); otherwise the notification is applied
 * again to a fresh read, up to {@code app.workload.max-update-attempts} times.
 */
@Service
public class TrainerWorkloadServiceImpl implements TrainerWorkloadService {
    private static final Logger log = LoggerFactory.getLogger(TrainerWorkloadServiceImpl.class);

    private final TrainerTrainingSummaryRepository repository;
    private final int maxUpdateAttempts;

    public TrainerWorkloadServiceImpl(TrainerTrainingSummaryRepository repository,
                                      @Value("${app.workload.max-update-attempts:10}") int maxUpdateAttempts) {
        if (maxUpdateAttempts < 1) {
            throw new IllegalArgumentException("app.workload.max-update-attempts must be at least 1");
        }
        this.repository = repository;
        this.maxUpdateAttempts = maxUpdateAttempts;
    }

    @Override
    public void processWorkload(TrainerWorkloadRequestDto request) {
        log.info("[OPERATION] process {} trainer={} training={} date={} duration={}min", request.actionType(),
                request.trainerUsername(), request.trainingId(), request.trainingDate(), request.trainingDuration());
        for (int attempt = 1; attempt <= maxUpdateAttempts; attempt++) {
            if (tryApply(request)) {
                return;
            }
            log.info("[OPERATION] trainer {} document changed concurrently, applying {} again (attempt {}/{})",
                    request.trainerUsername(), request.actionType(), attempt + 1, maxUpdateAttempts);
        }
        log.warn("[OPERATION] giving up on {} for trainer {} after {} conflicting attempts", request.actionType(),
                request.trainerUsername(), maxUpdateAttempts);
        throw new WorkloadUpdateConflictException(request.trainerUsername(), maxUpdateAttempts);
    }

    /** One read-modify-write. {@code false} when another consumer changed the document first. */
    private boolean tryApply(TrainerWorkloadRequestDto request) {
        String username = request.trainerUsername();
        Optional<TrainerTrainingSummary> found = repository.findByTrainerUsername(username);
        log.debug("[OPERATION] find trainer document username={} found={}", username, found.isPresent());

        TrainerTrainingSummary summary = found.orElseGet(() -> TrainerTrainingSummary.newFor(username));
        if (!apply(summary, request)) {
            return true;
        }
        summary.updateTrainer(request.trainerFirstName(), request.trainerLastName(), request.isActive());

        if (found.isEmpty()) {
            try {
                repository.create(summary);
            } catch (DuplicateKeyException e) {
                log.debug("[OPERATION] trainer {} document was created by another consumer", username);
                return false;
            }
            log.info("[OPERATION] created trainer document username={}", username);
            return true;
        }
        if (!repository.updateByUsername(summary)) {
            return false;
        }
        log.info("[OPERATION] saved trainer document username={} version={}", username, summary.getVersion());
        return true;
    }

    /** Changes the document in memory. {@code false} when the notification changes nothing (duplicate, late). */
    private boolean apply(TrainerTrainingSummary summary, TrainerWorkloadRequestDto request) {
        int year = request.trainingDate().getYear();
        int month = request.trainingDate().getMonthValue();
        int duration = request.trainingDuration();
        boolean add = request.actionType() == TrainerWorkloadRequestDto.ActionType.ADD;
        Long trainingId = request.trainingId();

        if (trainingId == null) {
            return add ? addDuration(summary, year, month, duration, "no training ID")
                    : subtractLegacy(summary, year, month, duration);
        }

        Optional<TrainingAction> recorded = summary.trainingAction(trainingId);
        if (add) {
            if (recorded.isPresent()) {
                log.warn("[OPERATION] training {} already recorded as {}, ignoring {}", trainingId, recorded.get(),
                        recorded.get() == TrainingAction.ADD ? "duplicate ADD" : "late ADD of a deleted training");
                return false;
            }
            summary.recordTraining(trainingId, TrainingAction.ADD);
            return addDuration(summary, year, month, duration, "training " + trainingId);
        }

        if (recorded.isEmpty()) {
            // The DELETE overtook its ADD (outbox retries, parallel consumers): remember it so the ADD is ignored
            summary.recordTraining(trainingId, TrainingAction.DELETE);
            log.warn("[OPERATION] no ADD recorded for training {} (trainer {}), stored the DELETE only", trainingId,
                    summary.getTrainerUsername());
            return true;
        }
        if (recorded.get() == TrainingAction.DELETE) {
            log.warn("[OPERATION] training {} already deleted, ignoring duplicate DELETE", trainingId);
            return false;
        }
        summary.recordTraining(trainingId, TrainingAction.DELETE);
        int before = summary.durationOf(year, month);
        if (before < duration) {
            log.warn("[OPERATION] {}/{} holds {}min, less than the {}min of training {}; clamping at 0", year,
                    month, before, duration, trainingId);
        }
        int after = summary.subtractDuration(year, month, duration);
        log.info("[OPERATION] {}/{} trainings summary duration {} -> {}min (training {} deleted)", year, month,
                before, after, trainingId);
        return true;
    }

    private boolean addDuration(TrainerTrainingSummary summary, int year, int month, int duration, String source) {
        int before = summary.durationOf(year, month);
        int after = summary.addDuration(year, month, duration);
        log.info("[OPERATION] {}/{} trainings summary duration {} -> {}min ({})", year, month, before, after, source);
        return true;
    }

    /** Legacy DELETE without a training ID: subtract only if the month holds at least that much. */
    private boolean subtractLegacy(TrainerTrainingSummary summary, int year, int month, int duration) {
        int before = summary.durationOf(year, month);
        if (before < duration) {
            log.warn("[OPERATION] {}/{} holds {}min, less than the {}min to delete (no training ID), nothing to "
                    + "subtract", year, month, before, duration);
            return false;
        }
        int after = summary.subtractDuration(year, month, duration);
        log.info("[OPERATION] {}/{} trainings summary duration {} -> {}min (no training ID, deleted)", year, month,
                before, after);
        return true;
    }

    @Override
    public TrainerMonthlySummaryResponseDto getTrainerMonthlySummary(String username) {
        log.info("[OPERATION] read summary trainer={}", username);
        return repository.findByTrainerUsername(username)
                .map(summary -> toResponse(summary, toYearlyDtos(summary.getYears())))
                .orElseGet(() -> unknownTrainer(username, List.of()));
    }

    @Override
    public TrainerMonthlySummaryResponseDto getTrainerMonthlySummaryForYear(String username, Integer year) {
        log.info("[OPERATION] read summary trainer={} year={}", username, year);
        Optional<TrainerTrainingSummary> found = repository.findByTrainerUsername(username);
        List<MonthlySummaryDto> months = found.stream()
                .flatMap(summary -> summary.getYears().stream())
                .filter(y -> year.equals(y.getYear()))
                .findFirst()
                .map(y -> toMonthlyDtos(y.getMonths()))
                .orElse(List.of());
        List<YearlySummaryDto> yearly = List.of(new YearlySummaryDto(year, months));
        return found.map(summary -> toResponse(summary, yearly)).orElseGet(() -> unknownTrainer(username, yearly));
    }

    @Override
    public TrainerMonthlySummaryResponseDto getTrainerYearlySummary(String username) {
        return getTrainerMonthlySummary(username);
    }

    @Override
    public List<TrainerMonthlySummaryResponseDto> findTrainersByName(String firstName, String lastName) {
        List<TrainerMonthlySummaryResponseDto> found = repository
                .findByTrainerFirstNameAndTrainerLastName(firstName, lastName).stream()
                .sorted(Comparator.comparing(TrainerTrainingSummary::getTrainerUsername))
                .map(summary -> toResponse(summary, toYearlyDtos(summary.getYears())))
                .toList();
        log.info("[OPERATION] search trainers firstName={} lastName={} -> {} found", firstName, lastName, found.size());
        return found;
    }

    private static List<YearlySummaryDto> toYearlyDtos(List<YearSummary> years) {
        return years.stream()
                .sorted(Comparator.comparingInt(YearSummary::getYear))
                .map(y -> new YearlySummaryDto(y.getYear(), toMonthlyDtos(y.getMonths())))
                .toList();
    }

    private static List<MonthlySummaryDto> toMonthlyDtos(List<MonthSummary> months) {
        return months.stream()
                .sorted(Comparator.comparingInt(MonthSummary::getMonth))
                .map(m -> new MonthlySummaryDto(m.getMonth(), m.getTrainingsSummaryDuration()))
                .toList();
    }

    private static TrainerMonthlySummaryResponseDto toResponse(TrainerTrainingSummary summary,
                                                               List<YearlySummaryDto> yearly) {
        return new TrainerMonthlySummaryResponseDto(summary.getTrainerUsername(), summary.getTrainerFirstName(),
                summary.getTrainerLastName(), summary.getTrainerStatus(), yearly);
    }

    /** Unknown trainer: 200 with empty names, inactive, no durations (the contract the main app relies on). */
    private static TrainerMonthlySummaryResponseDto unknownTrainer(String username, List<YearlySummaryDto> yearly) {
        return new TrainerMonthlySummaryResponseDto(username, "", "", false, yearly);
    }
}
