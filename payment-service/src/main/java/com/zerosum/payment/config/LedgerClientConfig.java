package com.zerosum.payment.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.web.client.LedgerClient;
import com.zerosum.web.client.LedgerClientProperties;
import com.zerosum.web.client.RestLedgerClient;
import com.zerosum.web.client.ServiceCallInterceptor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(LedgerClientProperties.class)
public class LedgerClientConfig {

  @Bean
  LedgerClient ledgerClient(
      RestClient.Builder builder,
      LedgerClientProperties properties,
      ServiceCallInterceptor serviceCalls,
      ObjectMapper objectMapper) {
    return new RestLedgerClient(builder, properties, serviceCalls, objectMapper);
  }
}
