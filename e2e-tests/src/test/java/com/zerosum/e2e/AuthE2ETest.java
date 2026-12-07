package com.zerosum.e2e;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import com.zerosum.e2e.pages.DashboardPage;
import com.zerosum.e2e.pages.LoginPage;
import org.testng.annotations.Test;

public class AuthE2ETest extends BaseE2ETest {

  @Test
  public void newCustomerRegistersAndLandsOnAnEmptyDashboard() {
    DashboardPage dashboard =
        loginPage().register("E2E Customer", E2EConfig.uniqueEmail("auth"), E2EConfig.PASSWORD);
    assertTrue(dashboard.accountsTable().contains("No accounts yet"));
    dashboard.logout();
  }

  @Test
  public void wrongPasswordShowsAnErrorAndStaysOnLogin() {
    LoginPage login = loginPage().attemptLogin(E2EConfig.uniqueEmail("nobody"), "wrong-password");
    assertTrue(!login.errorMessage().isBlank());
    assertEquals(login.currentPath(), "/login");
  }

  @Test
  public void protectedPagesRedirectToLogin() {
    loginPage();
    driver.get(E2EConfig.baseUrl() + "/history");
    LoginPage login = new LoginPage(driver, E2EConfig.baseUrl()).waitUntilShown();
    assertEquals(login.currentPath(), "/login");
  }
}
