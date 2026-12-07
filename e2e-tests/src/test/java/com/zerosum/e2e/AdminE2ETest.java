package com.zerosum.e2e;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import com.zerosum.e2e.pages.AdminPage;
import com.zerosum.e2e.pages.DashboardPage;
import org.testng.SkipException;
import org.testng.annotations.Test;

public class AdminE2ETest extends BaseE2ETest {

  @Test
  public void customerDoesNotSeeTheAdminPage() {
    DashboardPage dashboard =
        loginPage().register("E2E Customer", E2EConfig.uniqueEmail("cust"), E2EConfig.PASSWORD);
    assertFalse(dashboard.hasNavLink("Reconciliation"));
    driver.get(E2EConfig.baseUrl() + "/admin");
    new DashboardPage(driver, E2EConfig.baseUrl()).waitUntilShown(); // redirected
    dashboard.logout();
  }

  @Test(dependsOnMethods = "customerDoesNotSeeTheAdminPage")
  public void adminRunsReconciliationAndSeesNoMismatches() {
    if (E2EConfig.adminEmail() == null || E2EConfig.adminPassword() == null) {
      throw new SkipException("Set ZEROSUM_ADMIN_EMAIL / ZEROSUM_ADMIN_PASSWORD to run");
    }
    AdminPage admin =
        loginPage().login(E2EConfig.adminEmail(), E2EConfig.adminPassword()).goToAdmin().runReconciliation();
    assertTrue(admin.latestReportRow().contains("COMPLETED"), admin.latestReportRow());
    assertEquals(admin.latestMismatchCount(), "0");
  }
}
