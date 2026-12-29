package com.example.orders;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import com.example.security.AppSecurityConfiguration;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import(AppSecurityConfiguration.class)
public class OrderProcessorApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderProcessorApplication.class, args);
    }
}
