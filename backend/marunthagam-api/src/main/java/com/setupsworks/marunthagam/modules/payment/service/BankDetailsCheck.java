package com.setupsworks.marunthagam.modules.payment.service;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.modules.payment.domain.BankDetails;
import com.setupsworks.marunthagam.modules.platform.api.ReferenceLookup;

import org.springframework.stereotype.Component;

/**
 * What a typed bank account must look like, for the business's own accounts and suppliers' alike. A known IFSC fills the
 * bank and branch from the directory; for an unknown one (or before the directory is loaded) the person types them.
 */
@Component
class BankDetailsCheck {

    private static final Pattern IFSC = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern NUMBER = Pattern.compile("^[0-9]{9,18}$");
    /** Shape only: a name, an @ and a handle. Only the bank can say the ID exists (R-64). */
    private static final Pattern UPI = Pattern.compile("^[a-z0-9][a-z0-9._-]{1,63}@[a-z][a-z0-9]{1,31}$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final int NAME_MAX = 200;

    private final ReferenceLookup reference;

    BankDetailsCheck(ReferenceLookup reference) {
        this.reference = reference;
    }

    /** As typed; {@code upiId} is null for the business's own accounts. {@code toString} never shows the number. */
    record Typed(String holderName, String ifsc, String bankName, String branchName, String accountNumber,
            String confirmAccountNumber, String upiId) {
        @Override
        public String toString() {
            return "Typed[ifsc=" + ifsc + "]";
        }
    }

    record Checked(BankDetails details, String number, String upiId) {
        @Override
        public String toString() {
            return "Checked[" + details + "]";
        }
    }

    Checked check(Typed in) {
        String holder = holder(in.holderName());
        String ifsc = trimmed(in.ifsc()).toUpperCase(Locale.ROOT);
        if (!IFSC.matcher(ifsc).matches()) {
            throw PaymentErrors.invalid("PAYMENT_BANK_IFSC_INVALID", "Enter an 11-character IFSC like HDFC0001234.");
        }
        String number = trimmed(in.accountNumber());
        if (!NUMBER.matcher(number).matches()) {
            throw PaymentErrors.invalid("PAYMENT_BANK_NUMBER_INVALID", "Enter an account number of 9 to 18 digits.");
        }
        if (!number.equals(trimmed(in.confirmAccountNumber()))) {
            throw PaymentErrors.invalid("PAYMENT_BANK_NUMBER_MISMATCH", "The two account numbers don't match.");
        }
        String upi = trimmed(in.upiId()).toLowerCase(Locale.ROOT);
        if (!upi.isEmpty() && !UPI.matcher(upi).matches()) {
            throw PaymentErrors.invalid("PAYMENT_BANK_UPI_INVALID", "Enter a UPI ID like name@bank.");
        }
        var known = reference.ifsc(ifsc);
        String bank = known.map(ReferenceLookup.Ifsc::bank)
                .orElseGet(() -> name(in.bankName(), "PAYMENT_BANK_NAME_REQUIRED", "Enter the bank's name."));
        String branch = known.map(ReferenceLookup.Ifsc::branch)
                .orElseGet(() -> name(in.branchName(), "PAYMENT_BANK_BRANCH_REQUIRED", "Enter the branch."));
        return new Checked(new BankDetails(holder, ifsc, bank, branch, number.substring(number.length() - 4)), number,
                upi.isEmpty() ? null : upi);
    }

    static String holder(String raw) {
        return name(raw, "PAYMENT_BANK_HOLDER_INVALID", "Enter the account holder's name.");
    }

    static String name(String raw, String code, String message) {
        String s = trimmed(raw).replaceAll("\\s+", " ");
        if (s.isEmpty() || s.length() > NAME_MAX || CONTROL.matcher(s).find()) {
            throw PaymentErrors.invalid(code, message);
        }
        return s;
    }

    /** The details as the audit log keeps them. */
    static Map<String, Object> auditValues(BankDetails d) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("holderName", d.holderName());
        values.put("ifsc", d.ifsc());
        values.put("bankName", d.bankName());
        values.put("branchName", d.branchName());
        values.put("accountLast4", d.last4());
        return values;
    }

    private static String trimmed(String raw) {
        return raw == null ? "" : raw.trim();
    }
}
