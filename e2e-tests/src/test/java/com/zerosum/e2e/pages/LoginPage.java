package com.zerosum.e2e.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;

public class LoginPage extends BasePage {

  private static final By EMAIL = By.id("email");
  private static final By PASSWORD = By.id("password");
  private static final By FULL_NAME = By.id("fullName");
  private static final By SUBMIT = By.id("submit");
  private static final By TOGGLE = By.id("toggle-mode");

  public LoginPage(WebDriver driver, String baseUrl) {
    super(driver, baseUrl);
  }

  /** Opens the login page logged out (the token lives in sessionStorage). */
  public LoginPage open() {
    driver.get(baseUrl + "/login");
    ((JavascriptExecutor) driver).executeScript("sessionStorage.clear()");
    driver.get(baseUrl + "/login");
    return waitUntilShown();
  }

  public LoginPage waitUntilShown() {
    visible(EMAIL);
    return this;
  }

  public DashboardPage register(String fullName, String email, String password) {
    click(TOGGLE);
    type(FULL_NAME, fullName);
    type(EMAIL, email);
    type(PASSWORD, password);
    click(SUBMIT);
    return new DashboardPage(driver, baseUrl).waitUntilShown();
  }

  public DashboardPage login(String email, String password) {
    attemptLogin(email, password);
    return new DashboardPage(driver, baseUrl).waitUntilShown();
  }

  public LoginPage attemptLogin(String email, String password) {
    type(EMAIL, email);
    type(PASSWORD, password);
    click(SUBMIT);
    return this;
  }
}
