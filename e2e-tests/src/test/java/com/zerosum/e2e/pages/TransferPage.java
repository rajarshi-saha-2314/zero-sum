package com.zerosum.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;

public class TransferPage extends BasePage {

  private static final By SOURCE = By.id("source");
  private static final By STATUS = By.id("transfer-status");
  private static final By RESULT = By.cssSelector("[data-testid=transfer-result]");

  public TransferPage(WebDriver driver, String baseUrl) {
    super(driver, baseUrl);
  }

  public TransferPage open() {
    driver.get(baseUrl + "/transfer");
    waitForText(SOURCE, "₹"); // accounts loaded
    return this;
  }

  public String sourceAccountText() {
    return visible(SOURCE).getText();
  }

  public TransferPage send(String destinationAccountNumber, String amount) {
    type(By.id("destination"), destinationAccountNumber);
    type(By.id("amount"), amount);
    click(By.id("send"));
    return this;
  }

  /** The saga is asynchronous: waits until the polled status reaches the expected final state. */
  public TransferPage waitForStatus(String status) {
    wait.until(ExpectedConditions.textToBe(STATUS, status));
    return this;
  }

  public String resultText() {
    return visible(RESULT).getText();
  }
}
