package com.clicklease.leasedemoapp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class LeaseDemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(LeaseDemoApplication.class, args);
    }
}
