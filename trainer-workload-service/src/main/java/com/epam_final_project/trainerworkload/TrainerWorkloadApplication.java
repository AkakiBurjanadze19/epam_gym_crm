package com.epam_final_project.trainerworkload;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

// JwtService, the password encoder and the shared security defaults come from gym-crm-common-security's
// auto-configuration (CommonSecurityAutoConfiguration); that package is deliberately not scanned.
@SpringBootApplication
@EnableScheduling
public class TrainerWorkloadApplication {
    public static void main(String[] args) {
        SpringApplication.run(TrainerWorkloadApplication.class, args);
    }
}