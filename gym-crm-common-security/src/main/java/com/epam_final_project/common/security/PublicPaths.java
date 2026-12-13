package com.epam_final_project.common.security;

import java.util.List;

/**
 * Request paths a service opens to anonymous callers in the shared JWT filter chain
 * ({@link CommonSecurityAutoConfiguration#jwtSecurityFilterChain}), on top of
 * {@link CommonSecurityAutoConfiguration#COMMON_PUBLIC_PATHS}. A service contributes them as one or more beans,
 * so the shared library does not need to know any service's endpoints.
 *
 * @param patterns Ant-style path patterns, matched for every HTTP method
 */
public record PublicPaths(List<String> patterns) {

    public PublicPaths {
        patterns = List.copyOf(patterns);
    }

    public static PublicPaths of(String... patterns) {
        return new PublicPaths(List.of(patterns));
    }
}
