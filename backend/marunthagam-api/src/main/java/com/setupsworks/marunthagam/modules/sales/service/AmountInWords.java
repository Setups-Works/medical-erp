package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** "Rupees One Hundred Eighteen Only", with Indian grouping. Mirrors amountInWords in the web app's printUtils. */
final class AmountInWords {

    private static final String[] ONES = { "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
            "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen" };
    private static final String[] TENS = { "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty",
            "Ninety" };
    private static final BigInteger CRORE = BigInteger.valueOf(10_000_000);

    private AmountInWords() {
    }

    /** Empty for a negative amount. */
    static String rupees(BigDecimal amount) {
        if (amount.signum() < 0) {
            return "";
        }
        BigDecimal exact = amount.setScale(2, RoundingMode.HALF_UP);
        int paise = exact.remainder(BigDecimal.ONE).movePointRight(2).intValueExact();
        return "Rupees " + whole(exact.toBigInteger()) + (paise > 0 ? " and " + below1000(paise) + " Paise" : "") + " Only";
    }

    private static String whole(BigInteger n) {
        if (n.signum() == 0) {
            return "Zero";
        }
        List<String> out = new ArrayList<>();
        BigInteger[] crore = n.divideAndRemainder(CRORE);
        if (crore[0].signum() > 0) {
            out.add(whole(crore[0]) + " Crore");
        }
        int rest = crore[1].intValueExact();
        add(out, rest / 100_000, " Lakh");
        add(out, rest % 100_000 / 1000, " Thousand");
        add(out, rest % 1000, "");
        return String.join(" ", out);
    }

    private static void add(List<String> out, int n, String unit) {
        if (n > 0) {
            out.add(below1000(n) + unit);
        }
    }

    private static String below1000(int n) {
        List<String> parts = new ArrayList<>();
        if (n >= 100) {
            parts.add(ONES[n / 100] + " Hundred");
        }
        int rest = n % 100;
        if (rest > 0) {
            parts.add(rest < 20 ? ONES[rest] : TENS[rest / 10] + (rest % 10 > 0 ? " " + ONES[rest % 10] : ""));
        }
        return String.join(" ", parts);
    }
}
