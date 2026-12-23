import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Salesman orders (MOB-02) on the MSW mocks: an order, a visit without one, a day without a connection, the team and the logins. */
async function open(page: Page, flag?: string) {
  await signUpThroughForm(page);
  if (flag) await page.evaluate((f) => sessionStorage.setItem("meno.mock.field", f), flag);
  await page.goto("/wholesale/salesman-orders/");
  await expect(page.getByRole("heading", { name: "Salesman orders" })).toBeVisible();
}
const visit = (page: Page, name: string) => page.getByRole("button", { name: `Visit ${name}` }).click();
/** Adds the customer's usual medicine and sets its quantity. */
async function usual(page: Page, qty: string) {
  await page.getByTestId("field-usual").getByRole("button", { name: "Amoxycillin 500 Capsule" }).click();
  await page.getByTestId("field-qty").fill(qty);
}

test("takes an order at the shop, shows it and withdraws it", async ({ page }) => {
  await open(page);
  await expect(page.getByTestId("field-customers")).toContainText("Example Medicals");
  await expect(page.getByTestId("field-customers")).not.toContainText("Placeholder Chemists");
  await visit(page, "Example Medicals");
  await expect(page.getByTestId("field-credit")).toContainText("44,600");
  await page.getByTestId("field-items-search").fill("amoxycillin");
  await page.getByTestId("field-items-results").getByRole("button", { name: /Amoxycillin 500/ }).click();
  await page.getByTestId("field-qty").fill("20");
  await expect(page.getByTestId("field-total")).toContainText("1,440.00");
  await page.getByTestId("field-send").click();
  await expect(page.getByText(/Order SO\/26-27\/00001 is with the office/)).toBeVisible();
  await expect(page.getByTestId("field-customers")).toContainText("Order taken");

  await page.getByRole("tab", { name: "My visits" }).click();
  await page.getByRole("button", { name: "Open the visit to Example Medicals" }).click();
  await expect(page.getByTestId("field-visit-detail")).toContainText("Waiting for the office");
  await page.getByTestId("field-withdraw").click();
  await page.getByTestId("field-withdraw-confirm").click();
  await expect(page.getByRole("alert").first()).toBeVisible();
  await page.getByTestId("field-withdraw-reason").fill("Customer changed their mind");
  await page.getByTestId("field-withdraw-confirm").click();
  await expect(page.getByTestId("field-visit-detail")).toContainText("Cancelled");
});

test("ends a visit without an order", async ({ page }) => {
  await open(page);
  await visit(page, "Example Medicals");
  await page.getByText("No order", { exact: true }).click();
  await page.getByTestId("field-end-visit").click();
  await expect(page.getByText("Choose how the visit ended.")).toBeVisible();
  await page.getByTestId("field-no-order").getByRole("combobox").click();
  await page.getByRole("option", { name: "Shop was shut" }).click();
  await page.getByTestId("field-end-visit").click();
  await expect(page.getByTestId("field-customers")).toContainText("Shop was shut");
});

test("a changed rate is shown before the order goes", async ({ page }) => {
  await open(page, "changed");
  await visit(page, "Example Medicals");
  await usual(page, "10");
  await expect(page.getByTestId("field-total")).toContainText("720.00");
  await page.getByTestId("field-send").click();
  await expect(page.getByTestId("field-order-form")).toContainText("is now");
  await expect(page.getByTestId("field-send")).toBeEnabled();
  await page.getByTestId("field-send").click();
  await expect(page.getByText(/is with the office/)).toBeVisible();
});

test("works from the phone without a connection and sends when it returns", async ({ page, context }) => {
  await open(page, "changed");
  await page.getByTestId("field-save-day").click();
  await expect(page.getByTestId("field-saved")).toContainText("Saved on this phone");
  await context.setOffline(true);
  await expect(page.getByText("Showing the day saved on this phone.", { exact: false })).toBeVisible();
  await visit(page, "Example Medicals");
  await usual(page, "10");
  await page.getByTestId("field-items-search").fill("amoxy plus");
  await page.getByTestId("field-items-results").getByRole("button", { name: /Amoxy Plus 625/ }).click();
  await expect(page.getByTestId("field-lines")).toContainText("Priced when sent");
  await expect(page.getByTestId("field-total")).toContainText("720.00 +");
  await page.getByTestId("field-send").click();
  await expect(page.getByTestId("field-customers")).toContainText("Waiting to send");
  await page.getByRole("tab", { name: "Waiting (1)" }).click();
  await expect(page.getByTestId("field-waiting")).toContainText("Amoxy Plus 625");

  await context.setOffline(false);
  await expect(page.getByTestId("field-waiting")).toContainText("Needs you");
  await page.getByTestId("field-accept-prices").click();
  await expect(page.getByText("Nothing is waiting.", { exact: false })).toBeVisible();
  await page.getByRole("tab", { name: "My visits" }).click();
  await expect(page.getByTestId("field-visits")).toContainText("SO/26-27/00001");
});

test("the owner sees the team's day and links logins", async ({ page }) => {
  await open(page, "unlinked");
  await expect(page.getByTestId("field-not-linked")).toBeVisible();
  await expect(page.getByTestId("field-team")).toContainText("Demo Salesman");
  await page.getByRole("button", { name: "Show the visits of Sample Salesman" }).click();
  await expect(page.getByRole("heading", { name: "Visits by Sample Salesman" })).toBeVisible();
  await page.getByRole("combobox", { name: "Login of Sample Salesman" }).click();
  await page.getByRole("option", { name: "Test Owner" }).click();
  await expect(page.getByText("Saved.", { exact: true })).toBeVisible();
  await page.getByRole("combobox", { name: "Login of Demo Salesman" }).click();
  await page.getByRole("option", { name: "Test Owner" }).click();
  await expect(page.getByText("This login already works as another salesman.")).toBeVisible();
});
