import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Fleet and riders (/delivery/fleet, DLV-03) on the MSW mocks. Fake data only. */
test("shows the fleet, adds a vehicle and an area, changes a rider and quotes the charge", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/delivery/fleet/");
  await expect(page.getByRole("heading", { level: 1, name: "Fleet and riders" })).toBeVisible();
  await expect(page.getByRole("row", { name: /Sample Rider/ })).toContainText("Working now");

  await page.getByRole("tab", { name: "Vehicles" }).click();
  await expect(page.getByRole("row", { name: /Red scooter/ })).toContainText("Ended");
  await page.getByRole("button", { name: "New vehicle" }).click();
  const form = page.getByTestId("fleet-form");
  await form.getByRole("button", { name: "Save" }).click();
  await expect(form).toContainText("Choose the kind of vehicle.");
  await form.getByLabel(/^Name/).fill("Blue cycle");
  await form.getByLabel(/^Kind/).click();
  await page.getByRole("option", { name: "Bicycle" }).click();
  await form.getByRole("button", { name: "Save" }).click();
  await expect(page.getByRole("row", { name: /Blue cycle/ })).toBeVisible();

  await page.getByRole("tab", { name: "Shifts" }).click();
  await expect(page.getByRole("row", { name: /09:00/ })).toContainText("Mon to Sat");
  await page.getByRole("tab", { name: "Delivery areas" }).click();
  await page.getByRole("button", { name: "New delivery area" }).click();
  await form.getByLabel(/^Name/).fill("Far side");
  await form.getByLabel(/^PIN codes/).fill("60003");
  await form.getByLabel(/^Delivery charge/).fill("40");
  await form.getByRole("button", { name: "Save" }).click();
  await expect(form).toContainText("Enter 6-digit PIN codes.");
  await form.getByLabel(/^PIN codes/).fill("600030, 600031");
  await form.getByRole("button", { name: "Save" }).click();
  await expect(page.getByRole("row", { name: /Far side/ })).toContainText("600030, 600031");

  await page.getByRole("tab", { name: "Riders" }).click();
  await page.getByRole("row", { name: /Sample Rider/ }).press("Enter");
  await form.getByLabel(/^Vehicle/).click();
  await page.getByRole("option", { name: "Blue cycle" }).click();
  await form.getByRole("button", { name: "Save" }).click();
  await expect(page.getByRole("row", { name: /Sample Rider/ })).toContainText("Blue cycle");
  await page.getByRole("tab", { name: "Performance" }).click();
  await expect(page.getByTestId("rider-performance")).toContainText("95%");
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);

  await page.goto("/delivery/");
  await page.getByLabel("PIN code").fill("600001");
  await expect(page.getByTestId("delivery-form")).toContainText("Near the shop: put a delivery charge of");
});
