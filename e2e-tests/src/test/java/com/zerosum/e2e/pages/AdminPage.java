package com.zerosum.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;

public class AdminPage extends BasePage {

  private static final By RUN = By.id("run-reconciliation");
  private static final By LATEST_ROW = By.cssSelector("[data-testid=reports] tbody tr");

  public AdminPage(WebDriver driver, String baseUrl) {
    super(driver, baseUrl);
  }

  public AdminPage waitUntilShown() {
    visible(RUN);
    return this;
  }

  public AdminPage runReconciliation() {
    click(RUN);
    wait.until(ExpectedConditions.elementToBeClickable(RUN)); // re-enabled when the run finishes
    return this;
  }

  public String latestReportRow() {
    return visible(LATEST_ROW).getText();
  }

  public String latestMismatchCount() {
    return visible(By.cssSelector("[data-testid=reports] tbody tr td:nth-child(5)")).getText();
  }
}
