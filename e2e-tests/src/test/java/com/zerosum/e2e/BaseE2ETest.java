package com.zerosum.e2e;

import java.time.Duration;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;

/** One Chrome per test class (Selenium Manager fetches the matching driver). */
public abstract class BaseE2ETest {

  protected WebDriver driver;
  protected WebDriverWait wait;

  @BeforeClass
  public void startBrowser() {
    ChromeOptions options = new ChromeOptions();
    if (E2EConfig.headless()) {
      options.addArguments("--headless=new");
    }
    options.addArguments("--window-size=1280,900");
    driver = new ChromeDriver(options);
    wait = new WebDriverWait(driver, Duration.ofSeconds(20));
  }

  @AfterClass(alwaysRun = true)
  public void stopBrowser() {
    if (driver != null) {
      driver.quit();
    }
  }

  protected WebElement visible(By by) {
    return wait.until(ExpectedConditions.visibilityOfElementLocated(by));
  }

  protected void type(String id, String text) {
    WebElement input = visible(By.id(id));
    input.clear();
    input.sendKeys(text);
  }

  protected void click(String id) {
    wait.until(ExpectedConditions.elementToBeClickable(By.id(id))).click();
  }

  /** Each test starts logged out (the token lives in sessionStorage). */
  protected void freshLoginPage() {
    driver.get(E2EConfig.baseUrl() + "/login");
    ((org.openqa.selenium.JavascriptExecutor) driver).executeScript("sessionStorage.clear()");
    driver.get(E2EConfig.baseUrl() + "/login");
  }

  protected void register(String email) {
    freshLoginPage();
    click("toggle-mode");
    type("fullName", "E2E Customer");
    type("email", email);
    type("password", E2EConfig.PASSWORD);
    click("submit");
    visible(By.cssSelector("[data-testid=accounts]"));
  }

  protected void login(String email, String password) {
    freshLoginPage();
    type("email", email);
    type("password", password);
    click("submit");
  }

  protected void logout() {
    click("logout");
    visible(By.id("email"));
  }
}
