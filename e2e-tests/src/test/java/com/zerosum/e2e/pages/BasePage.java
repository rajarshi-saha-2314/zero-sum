package com.zerosum.e2e.pages;

import java.time.Duration;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/** Shared waits and actions. Pages expose intent ("send transfer"), tests never touch locators. */
public abstract class BasePage {

  protected final WebDriver driver;
  protected final WebDriverWait wait;
  protected final String baseUrl;

  protected BasePage(WebDriver driver, String baseUrl) {
    this.driver = driver;
    this.baseUrl = baseUrl;
    this.wait = new WebDriverWait(driver, Duration.ofSeconds(20));
  }

  protected WebElement visible(By by) {
    return wait.until(ExpectedConditions.visibilityOfElementLocated(by));
  }

  protected void type(By by, String text) {
    WebElement input = visible(by);
    input.clear();
    input.sendKeys(text);
  }

  protected void click(By by) {
    wait.until(ExpectedConditions.elementToBeClickable(by)).click();
  }

  protected void waitForText(By by, String text) {
    wait.until(ExpectedConditions.textToBePresentInElementLocated(by, text));
  }

  public String errorMessage() {
    return visible(By.cssSelector("[data-testid=alert-error]")).getText();
  }

  public String currentPath() {
    return driver.getCurrentUrl().substring(baseUrl.length());
  }

  public LoginPage logout() {
    click(By.id("logout"));
    return new LoginPage(driver, baseUrl).waitUntilShown();
  }

  public boolean hasNavLink(String text) {
    return !driver.findElements(By.linkText(text)).isEmpty();
  }
}
