package com.mundusTest.pptest.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class SeaPreparacionConfig {
  @Bean("seaPreparacionExecutor")
  public ThreadPoolTaskExecutor seaPreparacionExecutor() {
    ThreadPoolTaskExecutor e = new ThreadPoolTaskExecutor();
    e.setCorePoolSize(1);
    e.setMaxPoolSize(1);
    e.setQueueCapacity(0);
    e.setThreadNamePrefix("sea-preparacion-");
    e.initialize();
    return e;
  }
}
