package com.epam_final_project.trainerworkload.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// No ObjectMapper bean here: Spring Boot's auto-configured mapper (and spring.jackson.* in application.yml)
// is used. Defining one would switch that auto-configuration off.
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final TransactionIdInterceptor transactionIdInterceptor;

    @Autowired
    public WebConfig(TransactionIdInterceptor transactionIdInterceptor) {
        this.transactionIdInterceptor = transactionIdInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(transactionIdInterceptor)
                .addPathPatterns("/api/**");
    }
}