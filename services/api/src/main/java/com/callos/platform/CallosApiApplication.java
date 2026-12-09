package com.callos.platform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point for the CallOS modular monolith API and worker runtime.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class CallosApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(CallosApiApplication.class, args);
    }
}
