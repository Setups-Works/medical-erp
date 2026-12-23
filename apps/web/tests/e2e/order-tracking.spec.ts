import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Order tracking (/track/, /track/rider/, DLV-02) on the MSW mocks. Fake data only. */
test("a customer follows an order", async ({ page }) => {
  await page.goto(`/track/?t=${"a".repeat(32)}`);
  const card = page.getByTestId("tracking");
  await expect(card).toContainText("Your order is on the way.");
  await expect(card).toContainText("To pay on delivery");
  await expect(card.getByRole("link", { name: "See the rider on a map" })).toHaveAttribute("href", /openstreetmap/);
  await page.goto(`/track/?t=${"0".repeat(32)}`);
  await expect(page.getByText("its tracking link has closed")).toBeVisible();
  await page.goto("/track/");
  await expect(page.getByText("This link isn’t complete.")).toBeVisible();
});

test("a rider starts and stops sharing", async ({ page, context }) => {
  await context.grantPermissions(["geolocation"]);
  await context.setGeolocation({ latitude: 13.08268, longitude: 80.27072 });
  await page.goto(`/track/rider/?t=${"b".repeat(32)}`);
  const card = page.getByTestId("rider-sharing");
  await expect(card).toContainText("Out for delivery: #1");
  await card.getByRole("button", { name: "Start sharing" }).click();
  await expect(card).toContainText("Sharing. Keep this page open.");
  await card.getByRole("button", { name: "Stop sharing" }).click();
  await expect(card.getByRole("button", { name: "Start sharing" })).toBeVisible();
});

test("staff make both links", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/delivery/");
  await page.getByRole("button", { name: "Tracking link" }).click();
  await expect(page.getByTestId("delivery-row").getByTestId("link-share")).toContainText("/track/?t=");
  await page.getByRole("button", { name: "Location link" }).click();
  await expect(page.getByTestId("delivery-riders").getByTestId("link-share")).toContainText("/track/rider/?t=");
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
