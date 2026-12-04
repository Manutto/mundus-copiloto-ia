package com.mundusTest.pptest;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PptestApplication {

  public static void main(String[] args) {
    SpringApplication.run(PptestApplication.class, args);
  }
}
