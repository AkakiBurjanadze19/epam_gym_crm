package com.epam_final_project.client;

import com.epam_final_project.exception.WorkloadServiceException;

import java.util.function.Predicate;

/**
 * {@code recordFailurePredicate} of the {@code workloadService} circuit breaker: a permanent client
 * error (400, 404, 409, 422) means the service is up and answered, so it must not help open the
 * circuit. Every other exception counts as a failure.
 */
public class WorkloadServiceFailurePredicate implements Predicate<Throwable> {

    @Override
    public boolean test(Throwable throwable) {
        return !(throwable instanceof WorkloadServiceException e && e.isPermanent());
    }
}
