import { expect, test, type Page } from "@playwright/test";
import { signIn, signOut, signUpThroughForm } from "./fixtures";

/**
 * /onboarding/devices, printer profiles and counters (DSK-03) on the MSW mocks: add and edit a profile with its
 * validation, the in-use refusals in words, a counter, assigning a device, the error states and a person without the
 * device permissions. One branch is seeded because the branch step is its own page. Fake data only.
 */
async function seedBranches(page: Page, staff = false) {
  await page.evaluate((withStaff) => {
    const key = "meno.mock-db.v1";
    const s = JSON.parse(sessionStorage.getItem(key) ?? "{}");
    const owner = s.users[0];
    const main = { id: crypto.randomUUID(), headOffice: true, details: { name: "Main shop", code: "HO" } };
    s.tenants[owner.tenantId].branches = [main];
    if (withStaff) s.users.push({ id: crypto.randomUUID(), tenantId: owner.tenantId, email: "priya@e2e.test", password: "x", fullName: "Priya Pharmacist", mobile: "9876500001", roles: ["PHARMACIST"], branchIds: [main.id], version: 0, emailVerified: true, mobileVerified: true });
    sessionStorage.setItem(key, JSON.stringify(s));
  }, staff);
}

async function addProfile(page: Page, name: string, copies = "1") {
  await page.getByTestId("printer-profile-add").click();
  const form = page.getByTestId("printer-profile-form");
  await form.getByLabel(/Profile name/).fill(name);
  await form.getByRole("combobox", { name: /Paper size/ }).click();
  await page.getByRole("option", { name: "Thermal 3 inch" }).click();
  await form.getByLabel(/Copies of each bill/).fill(copies);
  await form.getByTestId("printer-profile-save").click();
}

test.describe("printer profiles and counters", () => {
  test("add and edit a profile, add a counter, assign a device and meet the in-use refusals", async ({ page }) => {
    await signUpThroughForm(page);
    await seedBranches(page);
    await page.goto("/onboarding/devices/");

    // Honest empty states and the note about what is not built.
    await expect(page.getByTestId("printer-profile-empty")).toBeVisible();
    await expect(page.getByTestId("counter-empty")).toBeVisible();
    await expect(page.getByTestId("desktop-note")).toContainText("come with the desktop app (not built yet)");

    // Validation in the form: empty, then too many copies (the limit comes from the API).
    await page.getByTestId("printer-profile-add").click();
    const form = page.getByTestId("printer-profile-form");
    await form.getByTestId("printer-profile-save").click();
    await expect(form.getByText("Enter a name for this printer profile")).toBeVisible();
    await expect(form.getByText("Choose a paper size.")).toBeVisible();
    await form.getByLabel(/Profile name/).fill("Receipt");
    await form.getByRole("combobox", { name: /Paper size/ }).click();
    await page.getByRole("option", { name: "Thermal 3 inch" }).click();
    await form.getByLabel(/Copies of each bill/).fill("9");
    await form.getByTestId("printer-profile-save").click();
    await expect(form.getByText("Copies must be between 1 and 5.")).toBeVisible();
    await form.getByLabel(/Copies of each bill/).fill("2");
    await form.getByLabel(/Cut the paper/).check();
    await form.getByTestId("printer-profile-save").click();
    const profiles = page.getByTestId("printer-profile-list");
    await expect(profiles.getByText("Thermal 3 inch · 2 copies · auto cut")).toBeVisible();

    // The same name again is refused on the field.
    await addProfile(page, "receipt");
    await expect(page.getByText("already has an active printer profile")).toBeVisible();
    await page.getByTestId("printer-profile-form").getByRole("button", { name: "Cancel" }).click();

    // Edit.
    await profiles.getByRole("button", { name: "Edit Receipt" }).click();
    await page.getByTestId("printer-profile-form").getByLabel(/Copies of each bill/).fill("3");
    await page.getByTestId("printer-profile-save").click();
    await expect(profiles.getByText("3 copies")).toBeVisible();

    // A counter with that profile, and a device on the counter.
    await page.getByTestId("counter-add").click();
    const counterForm = page.getByTestId("counter-form");
    await counterForm.getByLabel(/Counter name/).fill("Counter 1");
    await counterForm.getByRole("combobox", { name: /Default printer profile/ }).click();
    await page.getByRole("option", { name: "Receipt" }).click();
    await counterForm.getByLabel(/cash drawer/).check();
    await counterForm.getByTestId("counter-column-MRP").uncheck();
    await counterForm.getByTestId("counter-save").click();
    const counters = page.getByTestId("counter-list");
    await expect(counters.getByText("Prints with Receipt")).toBeVisible();
    await expect(counters.getByText(/Cash drawer/)).toBeVisible();
    await counters.getByRole("button", { name: "Edit Counter 1" }).click();
    await expect(page.getByTestId("counter-column-MRP")).not.toBeChecked();
    await page.getByTestId("counter-form").getByRole("button", { name: "Cancel" }).click();

    await page.getByTestId("device-form").getByLabel(/Device name/).fill("PC 1");
    await page.getByTestId("device-save").click();
    const device = page.getByTestId("device-list");
    await device.getByRole("combobox", { name: "Counter for PC 1" }).click();
    await page.getByRole("option", { name: "Counter 1" }).click();
    await expect(device.getByRole("combobox", { name: "Counter for PC 1" })).toContainText("Counter 1");

    // In-use refusals, in words: the profile has an active counter, the counter has an active device.
    await profiles.getByRole("button", { name: "Edit Receipt" }).click();
    await page.getByTestId("printer-profile-form").getByLabel("Active").uncheck();
    await page.getByTestId("printer-profile-save").click();
    await expect(page.getByText("An active counter still prints with this profile")).toBeVisible();
    await page.getByTestId("printer-profile-form").getByRole("button", { name: "Cancel" }).click();

    await counters.getByRole("button", { name: "Edit Counter 1" }).click();
    await page.getByTestId("counter-form").getByLabel("Active").uncheck();
    await page.getByTestId("counter-save").click();
    await expect(page.getByText("An active device is assigned to this counter")).toBeVisible();
    await page.getByTestId("counter-form").getByRole("button", { name: "Cancel" }).click();

    // Free the device, then the counter and the profile can be made inactive.
    await device.getByRole("combobox", { name: "Counter for PC 1" }).click();
    await page.getByRole("option", { name: "No counter" }).click();
    await expect(device.getByRole("combobox", { name: "Counter for PC 1" })).toContainText("No counter");
    await counters.getByRole("button", { name: "Edit Counter 1" }).click();
    await page.getByTestId("counter-form").getByLabel("Active").uncheck();
    await page.getByTestId("counter-save").click();
    await expect(counters.getByText("Inactive")).toBeVisible();
    await profiles.getByRole("button", { name: "Edit Receipt" }).click();
    await page.getByTestId("printer-profile-form").getByLabel("Active").uncheck();
    await page.getByTestId("printer-profile-save").click();
    await expect(profiles.getByText("Inactive")).toBeVisible();

    // An inactive counter is no longer offered to the device.
    await expect(device.getByRole("combobox", { name: "Counter for PC 1" })).toBeDisabled();
  });

  test("a failed load says so and Try again recovers; a stale save offers Reload", async ({ page }) => {
    await signUpThroughForm(page);
    await seedBranches(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.devices", "fail"));
    await page.goto("/onboarding/devices/");
    const profileCard = page.getByTestId("printer-profiles");
    const counterCard = page.getByTestId("counters");
    await expect(profileCard.getByText("Something went wrong on our side")).toBeVisible();
    await expect(counterCard.getByText("Something went wrong on our side")).toBeVisible();

    await page.evaluate(() => sessionStorage.removeItem("meno.mock.devices"));
    await profileCard.getByRole("button", { name: "Try again" }).click();
    await counterCard.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByTestId("printer-profile-empty")).toBeVisible();
    await expect(page.getByTestId("counter-empty")).toBeVisible();

    await addProfile(page, "Receipt");
    await expect(page.getByTestId("printer-profile-list").getByText("Receipt")).toBeVisible();
    await page.evaluate(() => sessionStorage.setItem("meno.mock.devices", "conflict"));
    await page.getByRole("button", { name: "Edit Receipt" }).click();
    await page.getByTestId("printer-profile-form").getByLabel(/Copies of each bill/).fill("2");
    await page.getByTestId("printer-profile-save").click();
    await expect(page.getByText("Someone else changed this just now")).toBeVisible();
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.devices"));
    await page.getByTestId("printer-profile-form").getByRole("button", { name: "Reload" }).click();
    await expect(page.getByTestId("printer-profile-form")).toBeHidden();
    await expect(page.getByTestId("printer-profile-list").getByText("1 copy")).toBeVisible();
  });

  test("a person without the device permissions gets a friendly message, not the cards", async ({ page }) => {
    await signUpThroughForm(page);
    await seedBranches(page, true);
    await page.goto("/dashboard/");
    await signOut(page);
    await signIn(page, "priya@e2e.test", "x");
    await expect(page).not.toHaveURL(/\/login\//);
    await page.goto("/onboarding/devices/");
    await expect(page.getByTestId("printer-profile-add")).toHaveCount(0);
    await expect(page.getByText(/permission/i).first()).toBeVisible();
  });
});
