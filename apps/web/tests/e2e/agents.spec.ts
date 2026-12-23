import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Agents (/masters/agents, PTY-28) on the MSW mocks: the owner adds a commission agent, is told when a field is wrong,
 * changes them and opens the commission report. Runs on the counter-pc and phone projects. Fake data only.
 */
test.describe("agents and commission", () => {
  test("owner manages agents and reads the commission report", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/agents/");
    await expect(page.getByRole("heading", { level: 1, name: "Agents" })).toBeVisible();
    await expect(page.getByText("No agents yet.")).toBeVisible();

    await page.getByTestId("add-master").click();
    await page.getByTestId("master-code").fill("ag1");
    await page.getByTestId("master-name").fill("Asha Agencies");
    await page.getByTestId("master-pan").fill("WRONG");
    await page.getByTestId("master-commission").fill("101");
    await page.getByTestId("master-save").click();
    await expect(page.getByText("Enter the 10-character PAN, for example AAJCN0778N.")).toBeVisible();
    await expect(page.getByText("Enter a percent from 0 to 100, with up to 2 decimals.")).toBeVisible();
    await page.getByTestId("master-pan").fill("ABCDE1234F");
    await page.getByTestId("master-commission").fill("2.5");
    await page.getByTestId("master-save").click();
    const row = page.getByTestId("master-row");
    await expect(row).toContainText("AG1");
    await expect(row).toContainText("Commission 2.5%");

    await page.getByRole("button", { name: "Edit Asha Agencies" }).click();
    await page.getByTestId("master-commission").fill("3");
    await page.getByTestId("master-save").click();
    await expect(row).toContainText("Commission 3%");

    await page.getByTestId("tab-commission").click();
    await expect(page.getByTestId("cr-table")).toContainText("Asha Agencies");
    await page.getByRole("button", { name: "Customers of Asha Agencies" }).click();
    await expect(page.getByTestId("cr-customers")).toContainText("No customer is set to them yet.");
  });
});
