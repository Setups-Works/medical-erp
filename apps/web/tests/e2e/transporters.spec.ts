import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Transporters (/masters/transporters, PTY-26) on the MSW mocks: the owner sees the empty state, adds a transporter
 * (GSTIN checked), edits and deactivates it, searches and filters, and uses the keyboard. The mock switches
 * meno.mock.transporters (sample, error, conflict; also forbidden and empty) cover the other states. A billing operator gets the
 * access notice. Runs on the counter-pc and phone projects. Fake data only.
 */
const setSwitch = (value: string) => (page: import("@playwright/test").Page) => page.evaluate((v) => sessionStorage.setItem("meno.mock.transporters", v), value);

test.describe("transporters", () => {
  test("owner adds, changes and deactivates a transporter", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/transporters/");
    await expect(page.getByRole("heading", { level: 1, name: "Transporters" })).toBeVisible();
    await expect(page.getByText("No transporters yet.")).toBeVisible();

    await page.getByTestId("add-master").click();
    await page.getByTestId("master-save").click();
    await expect(page.getByText("Enter a name.")).toBeVisible();
    await page.getByTestId("master-name").fill("Speed Cargo");
    await page.getByTestId("master-gstin").fill("33ABCDE1234F1Z8");
    await page.getByTestId("master-mobile").fill("12345");
    await page.getByTestId("master-save").click();
    await expect(page.getByText("This GSTIN has a typing mistake: the last character doesn't match.")).toBeVisible();
    await expect(page.getByText("Enter a 10-digit mobile number starting with 6, 7, 8 or 9.")).toBeVisible();
    await page.getByTestId("master-gstin").fill("33ABCDE1234F1Z7");
    await page.getByTestId("master-mobile").fill("98765 43210");
    await page.getByTestId("master-save").click();
    const row = page.getByTestId("master-row");
    await expect(row).toHaveCount(1);
    await expect(row).toContainText("Speed Cargo");
    await expect(row).toContainText("+91 98765 43210");
    await expect(row).toContainText("33ABCDE1234F1Z7");

    // The same name is refused by the API's answer, shown under the field. Esc closes the form.
    await page.getByTestId("add-master").click();
    await page.getByTestId("master-name").fill("speed  cargo");
    await page.getByTestId("master-save").click();
    await expect(page.getByText("A transporter with this name already exists.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("master-form")).toHaveCount(0);

    await page.getByRole("button", { name: "Edit Speed Cargo" }).click();
    await page.getByTestId("master-name").fill("Speed Cargo Ltd");
    await page.getByRole("checkbox", { name: "Active" }).uncheck();
    await page.getByTestId("master-save").click();
    await expect(page.getByTestId("master-row")).toHaveCount(0);
    await page.getByRole("radio", { name: "All" }).click();
    await expect(page.getByTestId("master-row")).toContainText("Speed Cargo Ltd");
    await expect(page.getByTestId("master-row")).toContainText("Inactive");
  });

  test("search, status filter and the slash shortcut", async ({ page }) => {
    await signUpThroughForm(page);
    await setSwitch("sample")(page);
    await page.goto("/masters/transporters/");
    await expect(page.getByTestId("master-row")).toHaveCount(2);
    await page.keyboard.press("/");
    await expect(page.getByTestId("master-search")).toBeFocused();
    await page.keyboard.type("south");
    await expect(page.getByTestId("master-row")).toHaveCount(1);
    await expect(page.getByTestId("master-row")).toContainText("Southern Roadways");
    await page.getByTestId("master-search").fill("zzz");
    await expect(page.getByText("Nothing matches.")).toBeVisible();
    await page.getByTestId("master-search").fill("");
    await page.getByRole("radio", { name: "Inactive" }).click();
    await expect(page.getByTestId("master-row")).toHaveCount(1);
    await expect(page.getByTestId("master-row")).toContainText("Old Carriers");
  });

  test("a failing list shows the error and Try again; a stale save shows the conflict", async ({ page }) => {
    await signUpThroughForm(page);
    await setSwitch("sample,error")(page);
    await page.goto("/masters/transporters/");
    await expect(page.getByText("Something went wrong on our side.")).toBeVisible();
    await setSwitch("sample")(page);
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByTestId("master-row")).toHaveCount(2);

    await setSwitch("sample,conflict")(page);
    await page.getByRole("button", { name: "Edit Speed Cargo" }).click();
    await page.getByTestId("master-name").fill("Speed Cargo 2");
    await page.getByTestId("master-save").click();
    await expect(page.getByText(/Someone else changed this transporter/)).toBeVisible();
  });

  test("a billing operator gets the access notice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/masters/transporters/");
    await expect(page.getByTestId("transporters-denied")).toBeVisible();
    await expect(page.getByTestId("add-master")).toHaveCount(0);
  });

  test("a supplier gets a default transporter, mode and vehicle type", async ({ page }) => {
    await signUpThroughForm(page);
    await setSwitch("sample")(page);
    await page.goto("/masters/transporters/");
    await expect(page.getByTestId("master-row")).toHaveCount(2);
    await page.goto("/masters/suppliers/detail/?id=00000000-0000-4000-8000-000000000a01");
    const card = page.getByTestId("party-transport");
    await expect(card).toBeVisible();
    await expect(page.getByTestId("transport-save")).toBeDisabled();
    await card.getByRole("combobox", { name: "Transporter" }).click();
    await page.getByRole("option", { name: "Speed Cargo" }).click();
    await card.getByRole("combobox", { name: "Transport mode" }).click();
    await page.getByRole("option", { name: "Road" }).click();
    await card.getByRole("combobox", { name: "Vehicle type" }).click();
    await page.getByRole("option", { name: "Over dimensional cargo" }).click();
    await page.getByTestId("transport-save").click();
    await expect(card.getByRole("combobox", { name: "Transport mode" })).toContainText("Road");
    await expect(card.getByRole("combobox", { name: "Transporter" })).toContainText("Speed Cargo");
    await expect(page.getByTestId("transport-save")).toBeDisabled();
  });
});
