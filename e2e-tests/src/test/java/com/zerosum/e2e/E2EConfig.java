package com.zerosum.e2e;

import java.util.UUID;

final class E2EConfig {

  static final String PASSWORD = "e2e-Password-1";

  private E2EConfig() {}

  /** The frontend (which proxies /api to the gateway). */
  static String baseUrl() {
    return System.getProperty("e2e.baseUrl", "http://localhost:3000");
  }

  static boolean headless() {
    return Boolean.parseBoolean(System.getProperty("e2e.headless", "true"));
  }

  static String uniqueEmail(String prefix) {
    return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@e2e.zerosum.test";
  }

  /** Admin credentials come from the environment only, never from the repo. */
  static String adminEmail() {
    return System.getenv("ZEROSUM_ADMIN_EMAIL");
  }

  static String adminPassword() {
    return System.getenv("ZEROSUM_ADMIN_PASSWORD");
  }
}
