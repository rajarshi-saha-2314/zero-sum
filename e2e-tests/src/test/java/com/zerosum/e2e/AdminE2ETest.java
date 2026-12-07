package com.zerosum.e2e;

import static org.testng.Assert.assertTrue;

import org.openqa.selenium.By;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.testng.SkipException;
import org.testng.annotations.Test;

public class AdminE2ETest extends BaseE2ETest {

  @Test
  public void customerDoesNotSeeTheAdminPage() {
    register(E2EConfig.uniqueEmail("cust"));
    assertTrue(driver.findElements(By.linkText("Reconciliation")).isEmpty());
    driver.get(E2EConfig.baseUrl() + "/admin");
    visible(By.cssSelector("[data-testid=accounts]")); // redirected to the dashboard
    logout();
  }

  @Test(dependsOnMethods = "customerDoesNotSeeTheAdminPage")
  public void adminRunsReconciliationAndSeesNoMismatches() {
    if (E2EConfig.adminEmail() == null || E2EConfig.adminPassword() == null) {
      throw new SkipException("Set ZEROSUM_ADMIN_EMAIL / ZEROSUM_ADMIN_PASSWORD to run");
    }
    login(E2EConfig.adminEmail(), E2EConfig.adminPassword());
    visible(By.linkText("Reconciliation")).click();
    click("run-reconciliation");
    wait.until(ExpectedConditions.elementToBeClickable(By.id("run-reconciliation")));
    String latest = visible(By.cssSelector("[data-testid=reports] tbody tr")).getText();
    assertTrue(latest.contains("COMPLETED"), latest);
    String mismatches =
        visible(By.cssSelector("[data-testid=reports] tbody tr td:nth-child(5)")).getText();
    assertTrue(mismatches.equals("0"), "mismatches: " + mismatches);
  }
}
