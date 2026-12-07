package com.zerosum.e2e;

import com.zerosum.e2e.pages.LoginPage;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;

/** One Chrome per test class (Selenium Manager fetches the matching driver). */
public abstract class BaseE2ETest {

  protected WebDriver driver;

  @BeforeClass
  public void startBrowser() {
    ChromeOptions options = new ChromeOptions();
    if (E2EConfig.headless()) {
      options.addArguments("--headless=new");
    }
    options.addArguments("--window-size=1280,900");
    driver = new ChromeDriver(options);
  }

  @AfterClass(alwaysRun = true)
  public void stopBrowser() {
    if (driver != null) {
      driver.quit();
    }
  }

  protected LoginPage loginPage() {
    return new LoginPage(driver, E2EConfig.baseUrl()).open();
  }
}
