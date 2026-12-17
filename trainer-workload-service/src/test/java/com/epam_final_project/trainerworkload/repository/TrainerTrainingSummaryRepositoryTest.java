package com.epam_final_project.trainerworkload.repository;

import com.epam_final_project.trainerworkload.config.MongoSchemaInitializer;
import com.epam_final_project.trainerworkload.model.MonthSummary;
import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;
import com.epam_final_project.trainerworkload.model.TrainingAction;
import com.epam_final_project.trainerworkload.model.YearSummary;
import com.epam_final_project.trainerworkload.support.MongoTestContainer;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.bson.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import org.springframework.data.repository.core.support.RepositoryComposition.RepositoryFragments;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The repository, the {@code $jsonSchema} validator and the indexes against a real MongoDB (Testcontainers), without
 * a Spring context: the repository is built by Spring Data's {@link MongoRepositoryFactory} with the custom
 * fragment, and the schema by {@link MongoSchemaInitializer}, as at application startup.
 */
class TrainerTrainingSummaryRepositoryTest {

    private static SimpleMongoClientDatabaseFactory databaseFactory;
    private static MongoTemplate mongoTemplate;
    private static ValidatorFactory validatorFactory;
    private static TrainerTrainingSummaryRepository repository;

    @BeforeAll
    static void setUp() {
        databaseFactory = new SimpleMongoClientDatabaseFactory(MongoTestContainer.uri(MongoTestContainer.uniqueDatabase()));
        mongoTemplate = new MongoTemplate(databaseFactory);
        new MongoSchemaInitializer(mongoTemplate).initialize();
        validatorFactory = Validation.buildDefaultValidatorFactory();
        TrainerTrainingSummaryRepositoryImpl fragment =
                new TrainerTrainingSummaryRepositoryImpl(mongoTemplate, validatorFactory.getValidator());
        repository = new MongoRepositoryFactory(mongoTemplate).getRepository(TrainerTrainingSummaryRepository.class,
                RepositoryFragments.just(fragment));
    }

    @AfterAll
    static void tearDown() throws Exception {
        validatorFactory.close();
        databaseFactory.destroy();
    }

    @BeforeEach
    void clean() {
        mongoTemplate.remove(new Query(), TrainerTrainingSummary.class);
    }

    // ------------------------------------------------------------------ search by username

    @Test
    void create_thenFindByUsername_shouldReturnTheWholeDocument() {
        TrainerTrainingSummary created = repository.create(document("jane.trainer", "Jane", "Trainer"));

        assertNotNull(created.getId());
        TrainerTrainingSummary found = repository.findByTrainerUsername("jane.trainer").orElseThrow();
        assertEquals("Jane", found.getTrainerFirstName());
        assertEquals("Trainer", found.getTrainerLastName());
        assertTrue(found.getTrainerStatus());
        assertEquals(List.of(new YearSummary(2024, List.of(new MonthSummary(1, 60), new MonthSummary(3, 30)))),
                found.getYears());
        assertEquals(Map.of("101", TrainingAction.ADD, "102", TrainingAction.ADD), found.getTrainings());
        assertEquals(0, found.getVersion());
        assertTrue(repository.existsByTrainerUsername("jane.trainer"));
        assertTrue(repository.findByTrainerUsername("john.trainer").isEmpty());
        assertFalse(repository.existsByTrainerUsername("john.trainer"));
    }

    @Test
    void storedDocument_shouldHaveTheTaskSchema_withNumberDurationAndBooleanStatus() {
        repository.create(document("jane.trainer", "Jane", "Trainer"));

        Document raw = mongoTemplate.getCollection(TrainerTrainingSummary.COLLECTION).find().first();

        assertNotNull(raw);
        assertEquals(Boolean.TRUE, raw.get("trainerStatus"));
        Document month = raw.getList("years", Document.class).get(0).getList("months", Document.class).get(0);
        assertEquals(1, month.get("month"));
        assertEquals(Integer.valueOf(60), month.get("trainingsSummaryDuration"));
        assertEquals("ADD", raw.get("trainings", Document.class).get("101"));
    }

    @Test
    void create_shouldRejectASecondDocumentForTheSameUsername() {
        repository.create(document("jane.trainer", "Jane", "Trainer"));

        assertThrows(DuplicateKeyException.class, () -> repository.create(document("jane.trainer", "Other", "Name")));
        assertEquals(1, repository.count());
    }

    // ------------------------------------------------------------------ update by username

    @Test
    void updateByUsername_shouldReplaceTheContent_andIncrementTheVersion() {
        repository.create(document("jane.trainer", "Jane", "Trainer"));
        TrainerTrainingSummary read = repository.findByTrainerUsername("jane.trainer").orElseThrow();
        read.updateTrainer("Janet", "Coach", false);
        read.addDuration(2025, 2, 15);
        read.recordTraining(103L, TrainingAction.ADD);

        assertTrue(repository.updateByUsername(read));

        assertEquals(1, read.getVersion());
        TrainerTrainingSummary stored = repository.findByTrainerUsername("jane.trainer").orElseThrow();
        assertEquals("Janet", stored.getTrainerFirstName());
        assertEquals("Coach", stored.getTrainerLastName());
        assertFalse(stored.getTrainerStatus());
        assertEquals(15, stored.durationOf(2025, 2));
        assertEquals(3, stored.getTrainings().size());
        assertEquals(1, stored.getVersion());
    }

    @Test
    void updateByUsername_shouldRefuseAStaleVersion() {
        repository.create(document("jane.trainer", "Jane", "Trainer"));
        TrainerTrainingSummary first = repository.findByTrainerUsername("jane.trainer").orElseThrow();
        TrainerTrainingSummary second = repository.findByTrainerUsername("jane.trainer").orElseThrow();
        first.addDuration(2024, 1, 10);
        second.addDuration(2024, 1, 20);

        assertTrue(repository.updateByUsername(first));
        assertFalse(repository.updateByUsername(second), "read before the first update");

        assertEquals(0, second.getVersion(), "unchanged when nothing was written");
        assertEquals(70, repository.findByTrainerUsername("jane.trainer").orElseThrow().durationOf(2024, 1));
    }

    @Test
    void updateByUsername_shouldReturnFalse_forAnUnknownTrainer() {
        assertFalse(repository.updateByUsername(document("ghost.trainer", "Ghost", "Trainer")));
        assertEquals(0, repository.count());
    }

    // ------------------------------------------------------------------ validation

    @Test
    void invalidDocuments_shouldBeRefusedByBeanValidation_beforeReachingMongo() {
        TrainerTrainingSummary invalid = document("jane.trainer", "", "Trainer");

        assertThrows(ConstraintViolationException.class, () -> repository.create(invalid));
        assertThrows(ConstraintViolationException.class, () -> repository.updateByUsername(invalid));
        assertEquals(0, repository.count());
    }

    @Test
    void jsonSchema_shouldRejectAStringDuration() {
        Document raw = rawDocument();
        raw.getList("years", Document.class).get(0).getList("months", Document.class).get(0)
                .put("trainingsSummaryDuration", "60");

        assertThrows(DataIntegrityViolationException.class, () -> insertRaw(raw));
    }

    @Test
    void jsonSchema_shouldRejectANonBooleanStatus() {
        Document raw = rawDocument();
        raw.put("trainerStatus", "yes");

        assertThrows(DataIntegrityViolationException.class, () -> insertRaw(raw));
    }

    @Test
    void jsonSchema_shouldRejectMissingRequiredFields_andOutOfRangeValues() {
        Document noUsername = rawDocument();
        noUsername.remove("trainerUsername");
        Document month13 = rawDocument();
        month13.getList("years", Document.class).get(0).getList("months", Document.class).get(0).put("month", 13);
        Document unknownAction = rawDocument();
        unknownAction.put("trainings", new Document("101", "UPDATE"));

        assertThrows(DataIntegrityViolationException.class, () -> insertRaw(noUsername));
        assertThrows(DataIntegrityViolationException.class, () -> insertRaw(month13));
        assertThrows(DataIntegrityViolationException.class, () -> insertRaw(unknownAction));
    }

    @Test
    void jsonSchema_shouldAcceptAValidRawDocument() {
        insertRaw(rawDocument());

        assertTrue(repository.existsByTrainerUsername("raw.trainer"));
    }

    // ------------------------------------------------------------------ indexes

    @Test
    void indexes_shouldIncludeTheUniqueUsername_andTheFirstAndLastNameIndex() {
        List<IndexInfo> indexes = mongoTemplate.indexOps(TrainerTrainingSummary.class).getIndexInfo();

        IndexInfo username = index(indexes, TrainerTrainingSummary.USERNAME_INDEX);
        assertTrue(username.isUnique());
        assertEquals(List.of("trainerUsername"), username.getIndexFields().stream().map(f -> f.getKey()).toList());
        IndexInfo names = index(indexes, TrainerTrainingSummary.NAME_INDEX);
        assertEquals(List.of("trainerFirstName", "trainerLastName"),
                names.getIndexFields().stream().map(f -> f.getKey()).toList());
    }

    @Test
    void findByFirstAndLastName_shouldUseTheCompoundIndex() {
        repository.create(document("jane.trainer", "Jane", "Trainer"));
        repository.create(document("jane.trainer2", "Jane", "Trainer"));
        repository.create(document("john.trainer", "John", "Trainer"));

        List<TrainerTrainingSummary> found = repository.findByTrainerFirstNameAndTrainerLastName("Jane", "Trainer");

        assertEquals(List.of("jane.trainer", "jane.trainer2"),
                found.stream().map(TrainerTrainingSummary::getTrainerUsername).sorted().toList());
        Document plan = mongoTemplate.getCollection(TrainerTrainingSummary.COLLECTION)
                .find(new Document("trainerFirstName", "Jane").append("trainerLastName", "Trainer"))
                .explain();
        assertTrue(plan.toJson().contains(TrainerTrainingSummary.NAME_INDEX), "winning plan uses the index: " + plan);
    }

    // ------------------------------------------------------------------ helpers

    private static IndexInfo index(List<IndexInfo> indexes, String name) {
        return indexes.stream().filter(i -> name.equals(i.getName())).findFirst()
                .orElseThrow(() -> new AssertionError("index " + name + " missing: " + indexes));
    }

    private static void insertRaw(Document raw) {
        mongoTemplate.insert(raw, TrainerTrainingSummary.COLLECTION);
    }

    private static Document rawDocument() {
        return new Document("trainerUsername", "raw.trainer")
                .append("trainerFirstName", "Raw")
                .append("trainerLastName", "Trainer")
                .append("trainerStatus", true)
                .append("years", new ArrayList<>(List.of(new Document("year", 2024)
                        .append("months", new ArrayList<>(List.of(new Document("month", 1)
                                .append("trainingsSummaryDuration", 60)))))))
                .append("trainings", new Document("101", "ADD"))
                .append("version", 0L);
    }

    private static TrainerTrainingSummary document(String username, String firstName, String lastName) {
        TrainerTrainingSummary summary = TrainerTrainingSummary.newFor(username);
        summary.updateTrainer(firstName, lastName, true);
        summary.addDuration(2024, 3, 30);
        summary.addDuration(2024, 1, 60);
        summary.recordTraining(101L, TrainingAction.ADD);
        summary.recordTraining(102L, TrainingAction.ADD);
        return summary;
    }
}
