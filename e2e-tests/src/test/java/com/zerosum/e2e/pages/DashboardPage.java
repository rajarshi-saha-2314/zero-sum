package com.zerosum.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.Select;

public class DashboardPage extends BasePage {

  private static final By ACCOUNTS = By.cssSelector("[data-testid=accounts]");

  public DashboardPage(WebDriver driver, String baseUrl) {
    super(driver, baseUrl);
  }

  public DashboardPage open() {
    driver.get(baseUrl + "/");
    return waitUntilShown();
  }

  public DashboardPage waitUntilShown() {
    visible(ACCOUNTS);
    return this;
  }

  public String accountsTable() {
    return visible(ACCOUNTS).getText();
  }

  public DashboardPage openAccount(String type) {
    new Select(visible(By.id("account-type"))).selectByVisibleText(type);
    click(By.id("open-account"));
    visible(By.cssSelector("[data-testid=alert-ok]"));
    return this;
  }

  /** Deposits into the selected (first) account and waits until the new balance shows. */
  public DashboardPage deposit(String amount, String expectedBalanceText) {
    visible(By.id("deposit-account"));
    type(By.id("deposit-amount"), amount);
    click(By.id("deposit"));
    waitForText(ACCOUNTS, expectedBalanceText);
    return this;
  }

  public TransferPage goToTransfer() {
    return new TransferPage(driver, baseUrl).open();
  }

  public HistoryPage goToHistory() {
    return new HistoryPage(driver, baseUrl).open();
  }

  public AdminPage goToAdmin() {
    click(By.linkText("Reconciliation"));
    return new AdminPage(driver, baseUrl).waitUntilShown();
  }
}
