import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

const ROUTE = "/wholesale/credit/";
const useMock = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.credit", v), value);

/**
 * Customer credit limit (PTY-07, /wholesale/credit) on the MSW mocks: the owner sees the figures, statuses and use bars,
 * filters by status and search, changes a limit with a reason (the list and the history follow), grants and takes back an
 * override, and meets the empty, error, forbidden and conflict states.
 */
test.describe("customer credit limit", () => {
  test("the owner sees the customers with figures, statuses and the plain-words notes", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(ROUTE);
    await expect(page.getByRole("heading", { level: 1, name: "Customer credit limit" })).toBeVisible();
    await expect(page.getByTestId("credit-notes")).toContainText("Held bills and orders are not counted");

    const list = page.getByTestId("credit-list");
    // Biggest share of the limit used first: Alpha is over its limit (124.5 % of 1,00,000), no limit comes last.
    await expect(list.getByRole("button", { name: "Change credit terms of Alpha Medicals" })).toBeVisible();
    await expect(list).toContainText("₹1,24,500.00");
    await expect(list).toContainText("−₹24,500.00");
    await expect(list).toContainText("Over limit");
    await expect(list).toContainText("Near limit");
    await expect(list).toContainText("Overdue");
    await expect(list).toContainText("No limit");
    await expect(list).toContainText("124.5%");
    await expect(list).toContainText("52 days old");
    await expect(page.getByRole("radio", { name: /Over limit 1/ })).toBeVisible();
  });

  test("sets the open-bill and bill-age rules with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(ROUTE);
    const change = page.getByRole("button", { name: "Change credit terms of Alpha Medicals" });
    await change.click();
    await page.getByTestId("credit-max-bills").fill("0");
    await page.getByTestId("credit-reason").fill("Tighter rules");
    await page.getByTestId("credit-terms-save").click();
    await expect(page.getByTestId("credit-terms-form")).toContainText("Enter the most open bills from 1 to 1000");
    await page.getByTestId("credit-max-bills").fill("5");
    await page.getByTestId("credit-max-age").fill("45");
    await page.getByTestId("credit-terms-save").click();
    await expect(page.getByTestId("credit-terms-form")).toBeHidden();
    await expect(page.getByTestId("credit-list")).toContainText("1 open of 5 · age limit 45 days");
  });

  test("filters by status and by search, and Esc clears the search", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(ROUTE);
    const list = page.getByTestId("credit-list");
    await page.getByRole("radio", { name: /Near limit/ }).click();
    await expect(list).toContainText("Beta Pharmacy");
    await expect(list).not.toContainText("Alpha Medicals");
    await page.getByRole("radio", { name: "All" }).click();
    await page.keyboard.press("/");
    await page.getByTestId("credit-search").fill("delta");
    await expect(list).toContainText("Delta Health Mart");
    await expect(list).not.toContainText("Beta Pharmacy");
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("credit-search")).toHaveValue("");
    await expect(list).toContainText("Beta Pharmacy");
    await page.getByTestId("credit-search").fill("nobody here");
    await expect(list).toContainText("No customers match.");
  });

  test("changing the limit needs a reason, then the list and the history follow", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(ROUTE);
    await page.getByRole("button", { name: "Change credit terms of Delta Health Mart" }).click();
    const form = page.getByTestId("credit-terms-form");
    await expect(form).toContainText("Owes now");
    await form.getByTestId("credit-limit").fill("90000.50");
    await form.getByTestId("credit-days").fill("366");
    await form.getByTestId("credit-terms-save").click();
    await expect(form).toContainText("Enter credit days from 0 to 365.");
    await expect(form).toContainText("Give a reason of 3 to 200 characters.");
    await form.getByTestId("credit-days").fill("45");
    await form.getByTestId("credit-reason").fill("Paid on time for a year");
    await form.getByTestId("credit-terms-save").click();
    await expect(page.getByTestId("credit-terms-form")).toHaveCount(0);
    const list = page.getByTestId("credit-list");
    await expect(list).toContainText("₹90,000.50");
    await expect(list).toContainText("45 days");

    await page.getByRole("button", { name: "History of Delta Health Mart" }).click();
    const history = page.getByTestId("credit-history");
    await expect(history).toContainText("₹75,000.00 to ₹90,000.50");
    await expect(history).toContainText("Reason: Paid on time for a year");
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("credit-history")).toHaveCount(0);
  });

  test("a customer without terms of their own shows the group's, and Use group's terms goes back to them", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(ROUTE);
    const list = page.getByTestId("credit-list");
    // The group's limit (40,000) and days apply; the chip says where they come from, and customers with their own terms have none.
    await expect(page.getByTestId("credit-group-chip-CUS-000107").first()).toContainText("from group Hospitals");
    await expect(page.getByTestId("credit-group-chip-CUS-000101")).toHaveCount(0);
    await expect(list).toContainText("₹40,000.00");
    await expect(list).toContainText("30 days");

    // The sheet edits the customer's own terms: empty here, with the group named; an own value then goes back with the button.
    await page.getByRole("button", { name: "Change credit terms of Sample Hospital Wing" }).click();
    const form = page.getByTestId("credit-terms-form");
    await expect(form.getByTestId("credit-terms-group")).toContainText("Hospitals");
    await expect(form.getByTestId("credit-limit")).toHaveValue("");
    await form.getByTestId("credit-limit").fill("20000");
    await form.getByTestId("credit-reason").fill("Agreed a lower limit");
    await form.getByTestId("credit-terms-save").click();
    await expect(page.getByTestId("credit-terms-form")).toHaveCount(0);
    await expect(list).toContainText("₹20,000.00");

    await page.getByRole("button", { name: "Change credit terms of Sample Hospital Wing" }).click();
    await expect(form.getByTestId("credit-limit")).toHaveValue("20000");
    await form.getByTestId("credit-use-group").click();
    await expect(form.getByTestId("credit-limit")).toHaveValue("");
    await form.getByTestId("credit-reason").fill("Back to the group terms");
    await form.getByTestId("credit-terms-save").click();
    await expect(page.getByTestId("credit-terms-form")).toHaveCount(0);
    await expect(list).toContainText("₹40,000.00");
  });

  test("a clash with someone else's change is explained", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(ROUTE);
    await useMock(page, "conflict");
    await page.getByRole("button", { name: "Change credit terms of Beta Pharmacy" }).click();
    const form = page.getByTestId("credit-terms-form");
    await form.getByTestId("credit-limit").fill("250000");
    await form.getByTestId("credit-reason").fill("Bigger orders now");
    await form.getByTestId("credit-terms-save").click();
    await expect(form).toContainText("Someone else changed this customer just now");
  });

  test("an override is granted, shown on the row and taken back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(ROUTE);
    // A customer with no limit has nothing to override.
    await expect(page.getByRole("button", { name: "Override the limit of Epsilon Chemists" })).toHaveCount(0);
    await page.getByRole("button", { name: "Override the limit of Alpha Medicals" }).click();
    const form = page.getByTestId("override-form");
    await page.getByTestId("override-save").click();
    await expect(form).toContainText("Enter the bill value you allow, above 0, with up to 2 decimals.");
    await form.getByTestId("override-amount").fill("30000");
    await form.getByTestId("override-reason").fill("Clinic needs medicines today");
    await page.getByTestId("override-save").click();
    await expect(page.getByTestId("override-form")).toHaveCount(0);
    await expect(page.getByTestId("credit-list")).toContainText("Override until");

    await page.getByRole("button", { name: "Override the limit of Alpha Medicals" }).click();
    await expect(page.getByTestId("override-current")).toContainText("₹30,000.00");
    await page.getByTestId("override-revoke").click();
    await expect(page.getByTestId("override-current")).toHaveCount(0);
    await expect(page.getByTestId("credit-list")).not.toContainText("Override until");
  });

  test("empty, error, forbidden and no-permission states", async ({ page }) => {
    await signUpThroughForm(page);
    await useMock(page, "empty");
    await page.goto(ROUTE);
    await expect(page.getByTestId("credit-list")).toContainText("No customers yet");

    await useMock(page, "error");
    await page.goto(ROUTE);
    await expect(page.getByText("Something went wrong on our side")).toBeVisible();
    await useMock(page, "sample");
    await page.getByTestId("credit-retry").click();
    await expect(page.getByTestId("credit-list")).toContainText("Alpha Medicals");

    await useMock(page, "forbidden");
    await page.goto(ROUTE);
    await expect(page.getByText("You don’t have permission to see customer credit")).toBeVisible();
  });

  test("works without sideways scrolling and keeps every action reachable", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(ROUTE);
    await expect(page.getByTestId("credit-list")).toContainText("Alpha Medicals");
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);
    await expect(page.getByRole("button", { name: "History of Alpha Medicals" })).toBeVisible();
  });
});
