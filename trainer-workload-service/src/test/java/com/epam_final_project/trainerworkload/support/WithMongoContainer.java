package com.epam_final_project.trainerworkload.support;

import org.springframework.test.context.ContextConfiguration;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** For {@code @SpringBootTest} classes: the context uses the shared MongoDB test container. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ContextConfiguration(initializers = MongoTestContainer.Initializer.class)
public @interface WithMongoContainer {
}
