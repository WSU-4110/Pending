package com.pending;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PendingApplication {

    public static void main(String[] args) {
        SpringApplication.run(PendingApplication.class, args);
    }
}