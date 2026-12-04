package com.mundusTest.pptest.config;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class SeiaApiConfig {

  public static final String URL_BASE_SEIA =
      "https://arcgisv11.sea.gob.cl/server/rest/services/WEBServices/ProyectosSEIA/MapServer";

  @Bean("seiaRestClient")
  public RestClient seiaRestClient() {
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofSeconds(10));
    factory.setReadTimeout(Duration.ofSeconds(25));

    return RestClient.builder().baseUrl(URL_BASE_SEIA).requestFactory(factory).build();
  }
}
