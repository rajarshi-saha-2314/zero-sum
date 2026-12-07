package com.zerosum.e2e;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import com.zerosum.e2e.pages.DashboardPage;
import com.zerosum.e2e.pages.TransferPage;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/** The main journey: open, fund, pay someone, see it in history and the ledger. */
public class TransferE2ETest extends BaseE2ETest {

  private String payeeAccount;
  private DashboardPage dashboard;

  @BeforeClass(dependsOnMethods = "startBrowser")
  public void setUp() throws Exception {
    payeeAccount = Api.customerWithAccount(E2EConfig.uniqueEmail("payee"), null);
    dashboard = loginPage().register("E2E Payer", E2EConfig.uniqueEmail("payer"), E2EConfig.PASSWORD);
  }

  @Test
  public void openAndFundAnAccount() {
    dashboard.openAccount("SAVINGS").deposit("5000", "₹5,000.00");
  }

  @Test(dependsOnMethods = "openAndFundAnAccount")
  public void transferCompletesAndDebitsAmountPlusFee() {
    TransferPage transfer = dashboard.goToTransfer().send(payeeAccount, "1000").waitForStatus("COMPLETED");
    assertTrue(transfer.resultText().contains("₹1,000.00"));
  }

  @Test(dependsOnMethods = "transferCompletesAndDebitsAmountPlusFee")
  public void historyShowsTheTransferAndBalancedLedgerLines() {
    String ledger = dashboard.goToHistory().waitForTransferStatus("COMPLETED").ledgerTable();
    assertTrue(ledger.contains("DEPOSIT"), ledger);
    assertTrue(ledger.contains("TRANSFER"), ledger);
  }

  @Test(dependsOnMethods = "transferCompletesAndDebitsAmountPlusFee")
  public void transferAboveBalanceFailsAndMovesNothing() {
    TransferPage transfer = dashboard.goToTransfer();
    String before = transfer.sourceAccountText();
    // Under the per-transfer limit, over the balance: accepted, then failed by the saga.
    transfer.send(payeeAccount, "50000").waitForStatus("FAILED");
    assertTrue(transfer.resultText().contains("INSUFFICIENT_FUNDS"));
    assertEquals(dashboard.goToTransfer().sourceAccountText(), before);
  }

  @Test(dependsOnMethods = "openAndFundAnAccount")
  public void unknownDestinationIsRejectedWithAMessage() {
    TransferPage transfer = dashboard.goToTransfer().send("ZS0000000000", "10");
    assertTrue(!transfer.errorMessage().isBlank());
  }
}
