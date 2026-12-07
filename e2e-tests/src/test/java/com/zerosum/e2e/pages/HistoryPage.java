package com.zerosum.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

public class HistoryPage extends BasePage {

  private static final By TRANSFERS = By.cssSelector("[data-testid=transfers]");
  private static final By LEDGER = By.cssSelector("[data-testid=ledger]");

  public HistoryPage(WebDriver driver, String baseUrl) {
    super(driver, baseUrl);
  }

  public HistoryPage open() {
    driver.get(baseUrl + "/history");
    visible(TRANSFERS);
    return this;
  }

  public HistoryPage waitForTransferStatus(String status) {
    waitForText(TRANSFERS, status);
    return this;
  }

  public String ledgerTable() {
    return visible(LEDGER).getText();
  }
}
