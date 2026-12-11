import { z } from "zod";
import { ifsc } from "./fields";

/** The business's own bank account (ADM-02). Mirrors the API's rules; the number is typed twice. */

const name = (message: string) => z.string().trim().min(1, message).max(200, "Keep it under 200 characters.");
const optionalName = z.string().trim().max(200, "Keep it under 200 characters.");

export const bankAccountNumber = z.string().trim().regex(/^[0-9]{9,18}$/, "Enter an account number of 9 to 18 digits.");

export const newBankAccountForm = z
  .object({
    holderName: name("Enter the account holder's name."),
    ifsc,
    bankName: optionalName,
    branchName: optionalName,
    accountNumber: bankAccountNumber,
    confirmAccountNumber: z.string().trim().min(1, "Type the account number again."),
  })
  .refine((v) => v.accountNumber === v.confirmAccountNumber, { path: ["confirmAccountNumber"], message: "The two account numbers don't match." });

export const editBankAccountForm = z.object({ holderName: name("Enter the account holder's name."), active: z.boolean() });

export type NewBankAccountFormInput = z.input<typeof newBankAccountForm>;
export type NewBankAccountFormValues = z.output<typeof newBankAccountForm>;
export type EditBankAccountFormValues = z.output<typeof editBankAccountForm>;
