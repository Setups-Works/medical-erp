import { z } from "zod";

// ---------------------------------------------------------------- stock and sales statement (WHS-17): mirrors StockStatementService in marunthagam-api

export const STATEMENT_MONTH_PATTERN = /^\d{4}-(0[1-9]|1[0-2])$/;
export const STATEMENT_MONTH_MESSAGE = "Pick this month or an earlier one: a statement can't cover the future.";
export const STATEMENT_MONTH_REQUIRED = "Pick the month.";

/** The month of a statement: yyyy-MM and not after the current month (`currentMonth` is passed in so tests are exact). */
export const statementFilter = (currentMonth: string) =>
  z.object({
    month: z
      .string()
      .trim()
      .refine((v) => STATEMENT_MONTH_PATTERN.test(v), STATEMENT_MONTH_REQUIRED)
      .refine((v) => !STATEMENT_MONTH_PATTERN.test(v) || v <= currentMonth, STATEMENT_MONTH_MESSAGE),
  });

/** Emailing a company: the month and the company. The address is never typed here: the API uses the one on the company's record. */
export const statementEmailFor = (currentMonth: string) =>
  statementFilter(currentMonth).extend({ manufacturerId: z.string().min(1, "Choose the company to send it to.") });
