package com.mundusTest.pptest.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class SeaPdfLoteConfig {
  /** Un único hilo evita lanzar decenas de descargas simultáneas al sitio oficial. */
  @Bean("seaPdfLoteExecutor")
  public ThreadPoolTaskExecutor seaPdfLoteExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(1);
    executor.setMaxPoolSize(1);
    executor.setQueueCapacity(0);
    executor.setThreadNamePrefix("sea-pdf-lote-");
    executor.setWaitForTasksToCompleteOnShutdown(false);
    executor.initialize();
    return executor;
  }
}
