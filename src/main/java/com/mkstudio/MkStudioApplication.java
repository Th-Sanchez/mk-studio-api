package com.mkstudio;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class MkStudioApplication {

    public static void main(String[] args) {
        SpringApplication.run(MkStudioApplication.class, args);
    }
}
