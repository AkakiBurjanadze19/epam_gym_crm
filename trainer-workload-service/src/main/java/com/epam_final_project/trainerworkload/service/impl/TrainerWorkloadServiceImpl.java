package com.epam_final_project.trainerworkload.service.impl;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.dto.response.MonthlySummaryDto;
import com.epam_final_project.trainerworkload.dto.response.TrainerMonthlySummaryResponseDto;
import com.epam_final_project.trainerworkload.dto.response.YearlySummaryDto;
import com.epam_final_project.trainerworkload.model.TrainerWorkload;
import com.epam_final_project.trainerworkload.repository.MonthlySummaryProjection;
import com.epam_final_project.trainerworkload.repository.TrainerWorkloadRepository;
import com.epam_final_project.trainerworkload.repository.YearMonthSummaryProjection;
import com.epam_final_project.trainerworkload.service.TrainerWorkloadService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class TrainerWorkloadServiceImpl implements TrainerWorkloadService {
    private static final Logger log = LoggerFactory.getLogger(TrainerWorkloadServiceImpl.class);

    private final TrainerWorkloadRepository trainerWorkloadRepository;
    private final TransactionTemplate requiresNew;

    public TrainerWorkloadServiceImpl(TrainerWorkloadRepository trainerWorkloadRepository,
                                      PlatformTransactionManager transactionManager) {
        this.trainerWorkloadRepository = trainerWorkloadRepository;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Applies one notification in its own transaction. Notifications for the same training ID all read and write
     * that training's single row (unique {@code training_id}), so two that race (a redelivered ADD and a live DELETE,
     * or two deliveries of one ADD) both try to insert it and the database lets only one through. The loser fails
     * with a constraint violation (or a lock timeout) and is applied once more in a new transaction, where it sees
     * the winner's committed row and turns into an update or a no-op. The caller gets 200 either way.
     */
    @Override
    public void processWorkload(TrainerWorkloadRequestDto request) {
        log.info("Processing workload for trainer: {}, action: {}, training: {}, date: {}, duration: {}",
                request.trainerUsername(), request.actionType(), request.trainingId(), request.trainingDate(),
                request.trainingDuration());
        try {
            requiresNew.executeWithoutResult(status -> apply(request));
        } catch (DataIntegrityViolationException | ConcurrencyFailureException e) {
            log.info("Concurrent notification for training {} won the race ({}), applying {} again",
                    request.trainingId(), e.getClass().getSimpleName(), request.actionType());
            requiresNew.executeWithoutResult(status -> apply(request));
        }
    }

    private void apply(TrainerWorkloadRequestDto request) {
        boolean add = request.actionType() == TrainerWorkloadRequestDto.ActionType.ADD;
        if (request.trainingId() == null) {
            if (add) {
                addLegacy(request);
            } else {
                deleteLegacy(request);
            }
        } else if (add) {
            add(request);
        } else {
            delete(request);
        }
    }

    private void add(TrainerWorkloadRequestDto request) {
        Long trainingId = request.trainingId();
        Optional<TrainerWorkload> existing = trainerWorkloadRepository.findByTrainingId(trainingId);
        if (existing.isPresent()) {
            if (existing.get().isDeleted()) {
                // Outbox retries can deliver a DELETE before its ADD; the training no longer exists then
                log.warn("Training {} was already deleted, ignoring late ADD", trainingId);
            } else {
                log.warn("ADD for training {} already recorded, skipping duplicate delivery", trainingId);
            }
            return;
        }
        trainerWorkloadRepository.saveAndFlush(newRow(request, false));
        log.info("Added training workload for trainer: {} on date: {} with duration: {} (training {})",
                request.trainerUsername(), request.trainingDate(), request.trainingDuration(), trainingId);
    }

    private void delete(TrainerWorkloadRequestDto request) {
        Long trainingId = request.trainingId();
        Optional<TrainerWorkload> existing = trainerWorkloadRepository.findByTrainingId(trainingId);
        if (existing.isEmpty()) {
            // Keeps the training's place: a late ADD for it is then ignored
            trainerWorkloadRepository.saveAndFlush(newRow(request, true));
            log.warn("No ADD recorded for training {} (trainer {}), stored it as deleted",
                    trainingId, request.trainerUsername());
            return;
        }
        TrainerWorkload row = existing.get();
        if (row.isDeleted()) {
            log.warn("DELETE for training {} already recorded, skipping duplicate delivery", trainingId);
            return;
        }
        markDeleted(row, request);
        log.info("Deleted training workload for trainer: {} on date: {} (training {})",
                request.trainerUsername(), request.trainingDate(), trainingId);
    }

    /** Legacy callers without a training ID: no de-duplication. */
    private void addLegacy(TrainerWorkloadRequestDto request) {
        trainerWorkloadRepository.save(newRow(request, false));
        log.info("Added training workload for trainer: {} on date: {} with duration: {} (no training ID)",
                request.trainerUsername(), request.trainingDate(), request.trainingDuration());
    }

    /** Legacy callers without a training ID: remove one matching training (without ID) of that trainer and day. */
    private void deleteLegacy(TrainerWorkloadRequestDto request) {
        trainerWorkloadRepository
                .findOldestLegacyMatch(request.trainerUsername(), request.trainingDate(), request.trainingDuration())
                .ifPresentOrElse(row -> markDeleted(row, request),
                        () -> log.warn("No matching ADD for trainer {} on {} ({} min), nothing to subtract",
                                request.trainerUsername(), request.trainingDate(), request.trainingDuration()));
    }

    /** The row stops counting; the trainer's name and status are taken from this (latest) notification. */
    private void markDeleted(TrainerWorkload row, TrainerWorkloadRequestDto request) {
        row.setDeleted(true);
        row.setTrainerFirstName(request.trainerFirstName());
        row.setTrainerLastName(request.trainerLastName());
        row.setIsActive(request.isActive());
        trainerWorkloadRepository.saveAndFlush(row);
    }

    private TrainerWorkload newRow(TrainerWorkloadRequestDto request, boolean deleted) {
        return TrainerWorkload.builder()
                .trainingId(request.trainingId())
                .trainerUsername(request.trainerUsername())
                .trainerFirstName(request.trainerFirstName())
                .trainerLastName(request.trainerLastName())
                .isActive(request.isActive())
                .trainingDate(request.trainingDate())
                .trainingDuration(request.trainingDuration())
                .deleted(deleted)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public TrainerMonthlySummaryResponseDto getTrainerMonthlySummary(String username) {
        log.info("Retrieving monthly summary for trainer: {}", username);

        // Single query to fetch all monthly summaries (N+1 fix)
        List<YearMonthSummaryProjection> allSummaries = trainerWorkloadRepository
                .findAllMonthlySummariesByUsername(username);

        // Group by year
        Map<Integer, List<MonthlySummaryDto>> summariesByYear = allSummaries.stream()
                .collect(Collectors.groupingBy(
                        YearMonthSummaryProjection::getYear,
                        Collectors.mapping(
                                p -> new MonthlySummaryDto(p.getMonth(), p.getTrainingSummaryDuration()),
                                Collectors.toList()
                        )
                ));

        // Build yearly summaries sorted by year
        List<YearlySummaryDto> yearlySummaries = summariesByYear.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new YearlySummaryDto(entry.getKey(), entry.getValue()))
                .collect(Collectors.toList());

        return buildResponse(username, yearlySummaries);
    }

    @Override
    @Transactional(readOnly = true)
    public TrainerMonthlySummaryResponseDto getTrainerMonthlySummaryForYear(String username, Integer year) {
        log.info("Retrieving monthly summary for trainer: {} for year: {}", username, year);

        List<MonthlySummaryProjection> monthlyProjections =
                trainerWorkloadRepository.findMonthlySummaryByUsernameAndYear(username, year);

        List<MonthlySummaryDto> monthlySummaries = monthlyProjections.stream()
                .map(p -> new MonthlySummaryDto(p.getMonth(), p.getTrainingSummaryDuration()))
                .collect(Collectors.toList());

        List<YearlySummaryDto> yearlySummaries = List.of(new YearlySummaryDto(year, monthlySummaries));

        return buildResponse(username, yearlySummaries);
    }

    @Override
    @Transactional(readOnly = true)
    public TrainerMonthlySummaryResponseDto getTrainerYearlySummary(String username) {
        log.info("Retrieving yearly summary for trainer: {}", username);

        // Reuse the monthly summary logic which already groups by year
        return getTrainerMonthlySummary(username);
    }

    private TrainerMonthlySummaryResponseDto buildResponse(String username, List<YearlySummaryDto> yearlySummaries) {
        // Latest trainer info: the most recently changed row (single query)
        Optional<TrainerWorkload> latestOpt = trainerWorkloadRepository.findLatestByTrainerUsername(username);
        String firstName = "";
        String lastName = "";
        Boolean isActive = false;

        if (latestOpt.isPresent()) {
            TrainerWorkload latest = latestOpt.get();
            firstName = latest.getTrainerFirstName();
            lastName = latest.getTrainerLastName();
            isActive = latest.getIsActive();
        }

        return new TrainerMonthlySummaryResponseDto(username, firstName, lastName, isActive, yearlySummaries);
    }
}