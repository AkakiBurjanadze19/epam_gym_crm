package com.epam_final_project.trainerworkload.config;

import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;
import com.mongodb.MongoCommandException;
import com.mongodb.client.model.CreateCollectionOptions;
import com.mongodb.client.model.ValidationAction;
import com.mongodb.client.model.ValidationLevel;
import com.mongodb.client.model.ValidationOptions;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.MongoPersistentEntityIndexResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Creates the MongoDB schema of the trainer training summaries at startup, before the JMS listeners start:
 * <ol>
 *   <li>the collection {@value TrainerTrainingSummary#COLLECTION} with the {@code $jsonSchema} validator from
 *       {@value #SCHEMA_RESOURCE} (strict level, invalid writes fail), or the validator applied to an existing
 *       collection with {@code collMod};</li>
 *   <li>the indexes declared on {@link TrainerTrainingSummary}: unique username and first + last name.</li>
 * </ol>
 * Idempotent. {@code spring.data.mongodb.auto-index-creation} stays off, so nothing creates the collection
 * implicitly (without its validator) before this runs. Fails startup if MongoDB is unreachable.
 */
@Component
public class MongoSchemaInitializer implements SmartInitializingSingleton {

    static final String SCHEMA_RESOURCE = "mongo/trainer-training-summary.schema.json";
    private static final int NAMESPACE_EXISTS = 48;
    private static final Logger log = LoggerFactory.getLogger(MongoSchemaInitializer.class);

    private final MongoTemplate mongoTemplate;

    public MongoSchemaInitializer(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public void afterSingletonsInstantiated() {
        initialize();
    }

    public void initialize() {
        String collection = TrainerTrainingSummary.COLLECTION;
        Document validator = new Document("$jsonSchema", loadSchema());
        if (mongoTemplate.collectionExists(collection)) {
            applyValidator(collection, validator);
        } else {
            try {
                mongoTemplate.getDb().createCollection(collection, new CreateCollectionOptions()
                        .validationOptions(new ValidationOptions()
                                .validator(validator)
                                .validationLevel(ValidationLevel.STRICT)
                                .validationAction(ValidationAction.ERROR)));
                log.info("Created collection {} with its $jsonSchema validator", collection);
            } catch (MongoCommandException e) {
                if (e.getErrorCode() != NAMESPACE_EXISTS) {
                    throw e;
                }
                // another instance created it in the meantime
                applyValidator(collection, validator);
            }
        }
        ensureIndexes();
    }

    private void applyValidator(String collection, Document validator) {
        mongoTemplate.getDb().runCommand(new Document("collMod", collection)
                .append("validator", validator)
                .append("validationLevel", "strict")
                .append("validationAction", "error"));
        log.info("Applied the $jsonSchema validator to the existing collection {}", collection);
    }

    private void ensureIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps(TrainerTrainingSummary.class);
        MongoPersistentEntityIndexResolver resolver =
                new MongoPersistentEntityIndexResolver(mongoTemplate.getConverter().getMappingContext());
        resolver.resolveIndexFor(TrainerTrainingSummary.class).forEach(index -> {
            String name = indexOps.ensureIndex(index);
            log.info("Ensured index {} on {}", name, TrainerTrainingSummary.COLLECTION);
        });
    }

    static Document loadSchema() {
        try {
            return Document.parse(new ClassPathResource(SCHEMA_RESOURCE).getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the MongoDB schema " + SCHEMA_RESOURCE, e);
        }
    }
}
