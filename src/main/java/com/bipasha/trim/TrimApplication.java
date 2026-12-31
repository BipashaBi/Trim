package com.bipasha.trim;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class TrimApplication {
  public static void main(String[] args) {
    SpringApplication.run(TrimApplication.class, args);
  }
}
