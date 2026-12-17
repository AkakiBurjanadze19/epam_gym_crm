package com.epam_final_project.trainerworkload.config;

import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;
import com.epam_final_project.trainerworkload.support.MongoTestContainer;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.core.index.IndexInfo;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Schema creation against a real MongoDB, each test in a new database. */
class MongoSchemaInitializerTest {

    private SimpleMongoClientDatabaseFactory databaseFactory;
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void setUp() {
        databaseFactory = new SimpleMongoClientDatabaseFactory(MongoTestContainer.uri(MongoTestContainer.uniqueDatabase()));
        mongoTemplate = new MongoTemplate(databaseFactory);
    }

    @AfterEach
    void tearDown() throws Exception {
        mongoTemplate.getDb().drop();
        databaseFactory.destroy();
    }

    @Test
    void initialize_shouldCreateTheCollectionWithItsValidatorAndIndexes() {
        new MongoSchemaInitializer(mongoTemplate).afterSingletonsInstantiated();

        Document options = collectionOptions();
        assertEquals("strict", options.getString("validationLevel"));
        assertEquals("error", options.getString("validationAction"));
        assertEquals("Trainer's training summary",
                options.get("validator", Document.class).get("$jsonSchema", Document.class).getString("title"));
        assertEquals(List.of("_id_", TrainerTrainingSummary.NAME_INDEX, TrainerTrainingSummary.USERNAME_INDEX),
                indexNames());
    }

    @Test
    void initialize_shouldBeIdempotent() {
        MongoSchemaInitializer initializer = new MongoSchemaInitializer(mongoTemplate);

        initializer.initialize();
        initializer.initialize();

        assertEquals(3, indexNames().size());
        assertTrue(collectionOptions().containsKey("validator"));
    }

    @Test
    void initialize_shouldApplyTheValidatorToAnExistingCollection() {
        mongoTemplate.createCollection(TrainerTrainingSummary.COLLECTION);
        mongoTemplate.insert(new Document("trainerUsername", "before.schema"), TrainerTrainingSummary.COLLECTION);

        new MongoSchemaInitializer(mongoTemplate).initialize();

        assertTrue(collectionOptions().containsKey("validator"));
        assertThrows(DataIntegrityViolationException.class, () -> mongoTemplate.insert(
                new Document("trainerUsername", "after.schema"), TrainerTrainingSummary.COLLECTION));
    }

    @Test
    void loadSchema_shouldDescribeTheTaskFields() {
        Document properties = MongoSchemaInitializer.loadSchema().get("properties", Document.class);

        assertEquals("bool", properties.get("trainerStatus", Document.class).getString("bsonType"));
        assertTrue(properties.keySet().containsAll(List.of("trainerUsername", "trainerFirstName", "trainerLastName",
                "trainerStatus", "years")));
    }

    private Document collectionOptions() {
        Document info = mongoTemplate.getDb().listCollections()
                .filter(new Document("name", TrainerTrainingSummary.COLLECTION)).first();
        return info == null ? new Document() : info.get("options", Document.class);
    }

    private List<String> indexNames() {
        return mongoTemplate.indexOps(TrainerTrainingSummary.class).getIndexInfo().stream()
                .map(IndexInfo::getName).sorted().toList();
    }
}
