package com.zerosum.e2e;

import static org.testng.Assert.assertTrue;

import org.openqa.selenium.By;
import org.testng.annotations.Test;

public class AuthE2ETest extends BaseE2ETest {

  @Test
  public void newCustomerRegistersAndLandsOnAnEmptyDashboard() {
    register(E2EConfig.uniqueEmail("auth"));
    assertTrue(visible(By.cssSelector("[data-testid=accounts]")).getText().contains("No accounts yet"));
    logout();
  }

  @Test
  public void wrongPasswordShowsAnErrorAndStaysOnLogin() {
    login(E2EConfig.uniqueEmail("nobody"), "wrong-password");
    assertTrue(visible(By.cssSelector("[data-testid=alert-error]")).isDisplayed());
    assertTrue(driver.getCurrentUrl().endsWith("/login"));
  }

  @Test
  public void protectedPagesRedirectToLogin() {
    freshLoginPage();
    driver.get(E2EConfig.baseUrl() + "/history");
    visible(By.id("email"));
    assertTrue(driver.getCurrentUrl().endsWith("/login"));
  }
}
