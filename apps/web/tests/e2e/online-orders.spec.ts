import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Online orders (OMN-02, OMN-03, OMN-04, INT-06) on the MSW mocks. Fake data only. */
const noSideScroll = () => document.documentElement.scrollWidth - document.documentElement.clientWidth;

test.describe("online orders", () => {
  test("accepts an order as a draft bill and marks it ready", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/orders/online/");
    await page.getByRole("button", { name: "Open order of Test Customer" }).click();
    await page.getByTestId("order-qty-0").fill("0");
    await expect(page.getByTestId("online-order")).toContainText("Enter a quantity above 0.");
    await page.getByTestId("order-qty-0").fill("3");
    await page.getByTestId("order-save").click();
    await expect(page.getByTestId("order-accept")).toBeEnabled();
    await page.getByTestId("order-accept").click();
    await expect(page.getByTestId("online-order")).toContainText("recall the held bill");
    await page.getByRole("button", { name: "Mark ready" }).click();
    await expect(page.getByTestId("online-order")).toContainText("READY");
    expect(await page.evaluate(noSideScroll)).toBeLessThanOrEqual(0);
  });

  test("will not switch a channel on unconfirmed, then shows the order page link", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/orders/online/");
    await page.getByRole("tab", { name: "Channels" }).click();
    await page.getByTestId("channel-CUSTOMER_APP-enabled").check();
    await page.getByTestId("channel-CUSTOMER_APP-save").click();
    await expect(page.getByTestId("channel-CUSTOMER_APP")).toContainText("Confirm that you have checked");
    await page.getByTestId("channel-CUSTOMER_APP-rulesConfirmed").check();
    await page.getByTestId("channel-CUSTOMER_APP-save").click();
    await expect(page.getByTestId("shop-link")).toContainText("/shop/?k=test-shop");
    expect(await page.evaluate(noSideScroll)).toBeLessThanOrEqual(0);
  });

  test("a customer orders, follows, cancels and orders again", async ({ page }) => {
    await page.goto("/shop/?k=test-shop");
    await expect(page.getByRole("heading", { name: "Test Medicals" })).toBeVisible();
    await page.getByTestId("shop-send").click();
    await expect(page.getByText("Add at least one medicine.")).toBeVisible();
    await expect(page.getByText("Enter your name.")).toBeVisible();
    await page.getByTestId("shop-search").fill("para");
    await page.getByRole("button", { name: "Add Paracetamol 500" }).click();
    await page.getByTestId("shop-name").fill("Test Person");
    await page.getByTestId("shop-phone").fill("9876543210");
    await page.getByTestId("shop-send").click();
    await expect(page.getByTestId("shop-tracking")).toContainText("Sent to the shop");
    await page.getByRole("button", { name: "Cancel order" }).click();
    await expect(page.getByTestId("shop-tracking")).toContainText("Cancelled");
    await page.getByRole("button", { name: "Order again" }).click();
    await expect(page.getByTestId("shop-line")).toContainText("Paracetamol 500");
    expect(await page.evaluate(noSideScroll)).toBeLessThanOrEqual(0);
  });
});
