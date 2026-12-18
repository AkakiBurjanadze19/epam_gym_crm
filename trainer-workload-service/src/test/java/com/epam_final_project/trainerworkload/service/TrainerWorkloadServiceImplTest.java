package com.epam_final_project.trainerworkload.service;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto.ActionType;
import com.epam_final_project.trainerworkload.dto.response.MonthlySummaryDto;
import com.epam_final_project.trainerworkload.dto.response.TrainerMonthlySummaryResponseDto;
import com.epam_final_project.trainerworkload.dto.response.YearlySummaryDto;
import com.epam_final_project.trainerworkload.exception.WorkloadUpdateConflictException;
import com.epam_final_project.trainerworkload.model.MonthSummary;
import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;
import com.epam_final_project.trainerworkload.model.TrainingAction;
import com.epam_final_project.trainerworkload.model.YearSummary;
import com.epam_final_project.trainerworkload.repository.TrainerTrainingSummaryRepository;
import com.epam_final_project.trainerworkload.service.impl.TrainerWorkloadServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The event processing rules of the NoSQL task against a mocked repository: find the trainer's document by
 * username, create it when missing, otherwise find the year/month and add (or subtract) the duration, then save.
 */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class TrainerWorkloadServiceImplTest {

    private static final String TRAINER = "jane.trainer";
    private static final LocalDate JAN_15 = LocalDate.of(2024, 1, 15);

    @Mock
    private TrainerTrainingSummaryRepository repository;

    private TrainerWorkloadServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new TrainerWorkloadServiceImpl(repository, 3);
    }

    // ------------------------------------------------------------------ new trainer document

    @Test
    void add_shouldCreateTheDocument_withYearAndMonthFromTheTrainingDate_whenTheTrainerHasNone() {
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.empty());

        service.processWorkload(request(101L, JAN_15, 60, ActionType.ADD));

        TrainerTrainingSummary created = captureCreated();
        assertEquals(TRAINER, created.getTrainerUsername());
        assertEquals("Jane", created.getTrainerFirstName());
        assertEquals("Trainer", created.getTrainerLastName());
        assertTrue(created.getTrainerStatus());
        assertEquals(List.of(new YearSummary(2024, List.of(new MonthSummary(1, 60)))), created.getYears());
        assertEquals(Map.of("101", TrainingAction.ADD), created.getTrainings());
        verify(repository, never()).updateByUsername(any());
    }

    @Test
    void delete_shouldCreateADocumentWithTheTombstoneOnly_whenTheTrainerHasNone() {
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.empty());

        service.processWorkload(request(101L, JAN_15, 60, ActionType.DELETE));

        TrainerTrainingSummary created = captureCreated();
        assertTrue(created.getYears().isEmpty(), "nothing to subtract");
        assertEquals(Map.of("101", TrainingAction.DELETE), created.getTrainings());
    }

    // ------------------------------------------------------------------ existing trainer document

    @Test
    void add_shouldAddTheDurationToTheExistingMonth() {
        TrainerTrainingSummary existing = document(4, 101L, JAN_15, 60);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));
        when(repository.updateByUsername(existing)).thenReturn(true);

        service.processWorkload(request(102L, JAN_15.plusDays(3), 45, ActionType.ADD));

        assertEquals(105, existing.durationOf(2024, 1));
        assertEquals(TrainingAction.ADD, existing.trainingAction(102L).orElseThrow());
        verify(repository).updateByUsername(existing);
        verify(repository, never()).create(any());
    }

    @Test
    void add_shouldCreateTheMonthAndTheYear_whenTheTrainingIsInANewOne() {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 60);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));
        when(repository.updateByUsername(existing)).thenReturn(true);

        service.processWorkload(request(102L, LocalDate.of(2024, 3, 1), 30, ActionType.ADD));
        service.processWorkload(request(103L, LocalDate.of(2023, 12, 31), 20, ActionType.ADD));

        assertEquals(List.of(2023, 2024), existing.getYears().stream().map(YearSummary::getYear).toList());
        assertEquals(List.of(new MonthSummary(1, 60), new MonthSummary(3, 30)), existing.getYears().get(1).getMonths());
        assertEquals(20, existing.durationOf(2023, 12));
    }

    @Test
    void add_shouldTakeTheTrainersNameAndStatusFromTheNotification() {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 60);
        existing.updateTrainer("Old", "Name", true);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));
        when(repository.updateByUsername(existing)).thenReturn(true);

        service.processWorkload(new TrainerWorkloadRequestDto(102L, TRAINER, "New", "Surname", false, JAN_15, 10,
                ActionType.ADD));

        assertEquals("New", existing.getTrainerFirstName());
        assertEquals("Surname", existing.getTrainerLastName());
        assertFalse(existing.getTrainerStatus());
    }

    @Test
    void add_shouldBeIgnored_whenTheTrainingIsAlreadyCounted(CapturedOutput output) {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 60);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));

        service.processWorkload(request(101L, JAN_15, 60, ActionType.ADD));

        assertEquals(60, existing.durationOf(2024, 1));
        verify(repository, never()).updateByUsername(any());
        verify(repository, never()).create(any());
        assertTrue(output.getOut().contains("ignoring duplicate ADD"));
    }

    @Test
    void add_shouldBeIgnored_whenTheTrainingWasAlreadyDeleted() {
        TrainerTrainingSummary existing = TrainerTrainingSummary.newFor(TRAINER);
        existing.recordTraining(101L, TrainingAction.DELETE);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));

        service.processWorkload(request(101L, JAN_15, 60, ActionType.ADD));

        assertTrue(existing.getYears().isEmpty(), "a late ADD must not count a deleted training");
        verify(repository, never()).updateByUsername(any());
    }

    @Test
    void delete_shouldSubtractTheDuration_andKeepTheMonth_whenOtherTrainingsRemain() {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 60);
        existing.addDuration(2024, 1, 40);
        existing.recordTraining(102L, TrainingAction.ADD);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));
        when(repository.updateByUsername(existing)).thenReturn(true);

        service.processWorkload(request(101L, JAN_15, 60, ActionType.DELETE));

        assertEquals(40, existing.durationOf(2024, 1));
        assertEquals(TrainingAction.DELETE, existing.trainingAction(101L).orElseThrow());
    }

    @Test
    void delete_shouldRemoveTheMonthAndTheYear_whenTheyBecomeEmpty() {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 60);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));
        when(repository.updateByUsername(existing)).thenReturn(true);

        service.processWorkload(request(101L, JAN_15, 60, ActionType.DELETE));

        assertTrue(existing.getYears().isEmpty());
    }

    @Test
    void delete_shouldClampAtZero_whenTheMonthHoldsLessThanTheTraining(CapturedOutput output) {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 30);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));
        when(repository.updateByUsername(existing)).thenReturn(true);

        service.processWorkload(request(101L, JAN_15, 60, ActionType.DELETE));

        assertTrue(existing.getYears().isEmpty());
        assertTrue(output.getOut().contains("clamping at 0"));
    }

    @Test
    void delete_shouldStoreATombstone_whenItArrivesBeforeTheAdd() {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 60);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));
        when(repository.updateByUsername(existing)).thenReturn(true);

        service.processWorkload(request(102L, JAN_15, 45, ActionType.DELETE));

        assertEquals(60, existing.durationOf(2024, 1), "nothing subtracted for a training that was never counted");
        assertEquals(TrainingAction.DELETE, existing.trainingAction(102L).orElseThrow());
        verify(repository).updateByUsername(existing);
    }

    @Test
    void delete_shouldBeIgnored_whenTheTrainingIsAlreadyDeleted() {
        TrainerTrainingSummary existing = TrainerTrainingSummary.newFor(TRAINER);
        existing.updateTrainer("Jane", "Trainer", true);
        existing.recordTraining(101L, TrainingAction.DELETE);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));

        service.processWorkload(request(101L, JAN_15, 60, ActionType.DELETE));

        verify(repository, never()).updateByUsername(any());
    }

    // ------------------------------------------------------------------ legacy notifications without training ID

    @Test
    void legacyAdd_shouldAlwaysAdd() {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 60);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));
        when(repository.updateByUsername(existing)).thenReturn(true);

        service.processWorkload(request(null, JAN_15, 15, ActionType.ADD));
        service.processWorkload(request(null, JAN_15, 15, ActionType.ADD));

        assertEquals(90, existing.durationOf(2024, 1));
        assertEquals(1, existing.getTrainings().size(), "trainings without ID are not tracked");
    }

    @Test
    void legacyDelete_shouldSubtract_whenTheMonthHoldsEnough() {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 60);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));
        when(repository.updateByUsername(existing)).thenReturn(true);

        service.processWorkload(request(null, JAN_15, 20, ActionType.DELETE));

        assertEquals(40, existing.durationOf(2024, 1));
    }

    @Test
    void legacyDelete_shouldChangeNothing_whenTheMonthHoldsLess() {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 60);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));

        service.processWorkload(request(null, JAN_15, 61, ActionType.DELETE));

        assertEquals(60, existing.durationOf(2024, 1));
        verify(repository, never()).updateByUsername(any());
    }

    @Test
    void legacyDelete_shouldNotCreateADocument_forAnUnknownTrainer() {
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.empty());

        service.processWorkload(request(null, JAN_15, 60, ActionType.DELETE));

        verify(repository, never()).create(any());
    }

    // ------------------------------------------------------------------ concurrent updates

    @Test
    void shouldApplyAgainToAFreshRead_whenTheVersionChangedConcurrently() {
        TrainerTrainingSummary stale = document(3, 101L, JAN_15, 60);
        TrainerTrainingSummary fresh = document(4, 101L, JAN_15, 60);
        fresh.addDuration(2024, 1, 30);
        fresh.recordTraining(103L, TrainingAction.ADD);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(stale), Optional.of(fresh));
        when(repository.updateByUsername(any())).thenReturn(false, true);

        service.processWorkload(request(102L, JAN_15, 45, ActionType.ADD));

        assertEquals(135, fresh.durationOf(2024, 1), "the other consumer's 30 minutes are kept");
        verify(repository, times(2)).updateByUsername(any());
    }

    @Test
    void shouldUpdateTheDocument_whenAnotherConsumerCreatedItFirst() {
        TrainerTrainingSummary createdMeanwhile = document(0, 101L, JAN_15, 60);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.empty(), Optional.of(createdMeanwhile));
        when(repository.create(any())).thenThrow(new DuplicateKeyException("E11000 duplicate key"));
        when(repository.updateByUsername(createdMeanwhile)).thenReturn(true);

        service.processWorkload(request(102L, JAN_15, 45, ActionType.ADD));

        assertEquals(105, createdMeanwhile.durationOf(2024, 1));
    }

    @Test
    void shouldGiveUp_afterTheMaximumNumberOfConflictingAttempts() {
        when(repository.findByTrainerUsername(TRAINER))
                .thenAnswer(invocation -> Optional.of(document(0, 101L, JAN_15, 60)));
        when(repository.updateByUsername(any())).thenReturn(false);

        WorkloadUpdateConflictException e = assertThrows(WorkloadUpdateConflictException.class,
                () -> service.processWorkload(request(102L, JAN_15, 45, ActionType.ADD)));

        assertTrue(e.getMessage().contains("jane.trainer"));
        verify(repository, times(3)).updateByUsername(any());
    }

    @Test
    void constructor_shouldRejectLessThanOneAttempt() {
        assertThrows(IllegalArgumentException.class, () -> new TrainerWorkloadServiceImpl(repository, 0));
    }

    // ------------------------------------------------------------------ logging

    @Test
    void processWorkload_shouldLogEachOperation(CapturedOutput output) {
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.empty());

        service.processWorkload(request(101L, JAN_15, 60, ActionType.ADD));

        String out = output.getOut();
        assertTrue(out.contains("[OPERATION] process ADD trainer=jane.trainer training=101 date=2024-01-15"));
        assertTrue(out.contains("[OPERATION] 2024/1 trainings summary duration 0 -> 60min (training 101)"));
        assertTrue(out.contains("[OPERATION] created trainer document username=jane.trainer"));
    }

    // ------------------------------------------------------------------ summaries

    @Test
    void monthlySummary_shouldListYearsAndMonthsInOrder() {
        TrainerTrainingSummary existing = TrainerTrainingSummary.newFor(TRAINER);
        existing.updateTrainer("Jane", "Trainer", true);
        existing.setYears(new ArrayList<>(List.of(
                new YearSummary(2024, new ArrayList<>(List.of(new MonthSummary(3, 30), new MonthSummary(1, 60)))),
                new YearSummary(2023, new ArrayList<>(List.of(new MonthSummary(12, 45)))))));
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));

        TrainerMonthlySummaryResponseDto summary = service.getTrainerMonthlySummary(TRAINER);

        assertEquals(new TrainerMonthlySummaryResponseDto(TRAINER, "Jane", "Trainer", true, List.of(
                new YearlySummaryDto(2023, List.of(new MonthlySummaryDto(12, 45))),
                new YearlySummaryDto(2024, List.of(new MonthlySummaryDto(1, 60), new MonthlySummaryDto(3, 30))))),
                summary);
        assertEquals(summary, service.getTrainerYearlySummary(TRAINER));
    }

    @Test
    void monthlySummary_shouldBeEmpty_forAnUnknownTrainer() {
        when(repository.findByTrainerUsername("nobody")).thenReturn(Optional.empty());

        assertEquals(new TrainerMonthlySummaryResponseDto("nobody", "", "", false, List.of()),
                service.getTrainerMonthlySummary("nobody"));
    }

    @Test
    void summaryForYear_shouldReturnThatYearOnly() {
        TrainerTrainingSummary existing = document(0, 101L, JAN_15, 60);
        existing.addDuration(2023, 5, 25);
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(existing));

        TrainerMonthlySummaryResponseDto summary = service.getTrainerMonthlySummaryForYear(TRAINER, 2024);

        assertEquals(List.of(new YearlySummaryDto(2024, List.of(new MonthlySummaryDto(1, 60)))),
                summary.yearlySummaries());
        assertEquals("Jane", summary.trainerFirstName());
    }

    @Test
    void summaryForYear_shouldListTheYearWithoutMonths_whenThereAreNone() {
        when(repository.findByTrainerUsername(TRAINER)).thenReturn(Optional.of(document(0, 101L, JAN_15, 60)));
        when(repository.findByTrainerUsername("nobody")).thenReturn(Optional.empty());

        assertEquals(List.of(new YearlySummaryDto(2019, List.of())),
                service.getTrainerMonthlySummaryForYear(TRAINER, 2019).yearlySummaries());
        TrainerMonthlySummaryResponseDto unknown = service.getTrainerMonthlySummaryForYear("nobody", 2024);
        assertEquals(new TrainerMonthlySummaryResponseDto("nobody", "", "", false,
                List.of(new YearlySummaryDto(2024, List.of()))), unknown);
    }

    @Test
    void findTrainersByName_shouldReturnEveryMatch_orderedByUsername_withTheirSummaries() {
        TrainerTrainingSummary second = TrainerTrainingSummary.newFor("jane.trainer1");
        second.updateTrainer("Jane", "Trainer", false);
        when(repository.findByTrainerFirstNameAndTrainerLastName("Jane", "Trainer"))
                .thenReturn(List.of(second, document(0, 101L, JAN_15, 60)));

        List<TrainerMonthlySummaryResponseDto> found = service.findTrainersByName("Jane", "Trainer");

        assertEquals(List.of(
                new TrainerMonthlySummaryResponseDto(TRAINER, "Jane", "Trainer", true,
                        List.of(new YearlySummaryDto(2024, List.of(new MonthlySummaryDto(1, 60))))),
                new TrainerMonthlySummaryResponseDto("jane.trainer1", "Jane", "Trainer", false, List.of())),
                found);
    }

    @Test
    void findTrainersByName_shouldReturnAnEmptyList_whenNoTrainerHasThatName() {
        when(repository.findByTrainerFirstNameAndTrainerLastName("No", "Body")).thenReturn(List.of());

        assertEquals(List.of(), service.findTrainersByName("No", "Body"));
    }

    // ------------------------------------------------------------------ helpers

    private TrainerTrainingSummary captureCreated() {
        ArgumentCaptor<TrainerTrainingSummary> created = ArgumentCaptor.forClass(TrainerTrainingSummary.class);
        verify(repository).create(created.capture());
        return created.getValue();
    }

    /** A stored document of {@value #TRAINER} with one counted training. */
    private static TrainerTrainingSummary document(long version, long trainingId, LocalDate date, int duration) {
        TrainerTrainingSummary summary = TrainerTrainingSummary.newFor(TRAINER);
        summary.setId("id-" + TRAINER);
        summary.updateTrainer("Jane", "Trainer", true);
        summary.setVersion(version);
        summary.addDuration(date.getYear(), date.getMonthValue(), duration);
        summary.recordTraining(trainingId, TrainingAction.ADD);
        return summary;
    }

    private static TrainerWorkloadRequestDto request(Long trainingId, LocalDate date, int duration,
                                                     ActionType action) {
        return new TrainerWorkloadRequestDto(trainingId, TRAINER, "Jane", "Trainer", true, date, duration, action);
    }
}
