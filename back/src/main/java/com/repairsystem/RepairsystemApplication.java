package com.repairsystem;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@MapperScan("com.repairsystem.dao")
public class RepairsystemApplication {
    public static void main(String[] args) {
        SpringApplication.run(RepairsystemApplication.class, args);
    }
}
