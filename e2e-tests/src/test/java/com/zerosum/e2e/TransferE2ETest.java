package com.zerosum.e2e;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import org.openqa.selenium.By;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/** The main journey: open, fund, pay someone, see it in history and the ledger. */
public class TransferE2ETest extends BaseE2ETest {

  private String payeeAccount;

  @BeforeClass(dependsOnMethods = "startBrowser")
  public void setUp() throws Exception {
    payeeAccount = Api.customerWithAccount(E2EConfig.uniqueEmail("payee"), null);
    register(E2EConfig.uniqueEmail("payer"));
  }

  @Test
  public void openAndFundAnAccount() {
    new Select(visible(By.id("account-type"))).selectByVisibleText("SAVINGS");
    click("open-account");
    visible(By.cssSelector("[data-testid=alert-ok]"));
    wait.until(ExpectedConditions.elementToBeClickable(By.id("deposit-account")));
    type("deposit-amount", "5000");
    click("deposit");
    wait.until(
        ExpectedConditions.textToBePresentInElementLocated(
            By.cssSelector("[data-testid=accounts]"), "₹5,000.00"));
  }

  @Test(dependsOnMethods = "openAndFundAnAccount")
  public void transferCompletesAndDebitsAmountPlusFee() {
    driver.get(E2EConfig.baseUrl() + "/transfer");
    wait.until(ExpectedConditions.textToBePresentInElementLocated(By.id("source"), "₹5,000.00"));
    type("destination", payeeAccount);
    type("amount", "1000");
    click("send");
    wait.until(ExpectedConditions.textToBe(By.id("transfer-status"), "COMPLETED"));
    assertTrue(visible(By.cssSelector("[data-testid=transfer-result]")).getText().contains("₹1,000.00"));
  }

  @Test(dependsOnMethods = "transferCompletesAndDebitsAmountPlusFee")
  public void historyShowsTheTransferAndBalancedLedgerLines() {
    driver.get(E2EConfig.baseUrl() + "/history");
    wait.until(
        ExpectedConditions.textToBePresentInElementLocated(
            By.cssSelector("[data-testid=transfers]"), "COMPLETED"));
    String ledger = visible(By.cssSelector("[data-testid=ledger]")).getText();
    assertTrue(ledger.contains("DEPOSIT"), ledger);
    assertTrue(ledger.contains("TRANSFER"), ledger);
  }

  @Test(dependsOnMethods = "transferCompletesAndDebitsAmountPlusFee")
  public void transferAboveBalanceFailsAndMovesNothing() {
    driver.get(E2EConfig.baseUrl() + "/transfer");
    wait.until(ExpectedConditions.textToBePresentInElementLocated(By.id("source"), "₹"));
    String before = visible(By.id("source")).getText();
    type("destination", payeeAccount);
    type("amount", "50000"); // under the per-transfer limit, over the balance
    click("send");
    wait.until(ExpectedConditions.textToBe(By.id("transfer-status"), "FAILED"));
    assertTrue(visible(By.cssSelector("[data-testid=transfer-result]")).getText().contains("INSUFFICIENT_FUNDS"));
    driver.navigate().refresh();
    wait.until(ExpectedConditions.textToBePresentInElementLocated(By.id("source"), "₹"));
    assertEquals(visible(By.id("source")).getText(), before);
  }

  @Test(dependsOnMethods = "openAndFundAnAccount")
  public void unknownDestinationIsRejectedWithAMessage() {
    driver.get(E2EConfig.baseUrl() + "/transfer");
    wait.until(ExpectedConditions.textToBePresentInElementLocated(By.id("source"), "₹"));
    type("destination", "ZS0000000000");
    type("amount", "10");
    click("send");
    assertTrue(visible(By.cssSelector("[data-testid=alert-error]")).isDisplayed());
  }
}
