package com.setupsworks.marunthagam.modules.assistant.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** AIA-09: a figure in the answer must be one Marunthagam worked out (or one the person typed). Otherwise the answer is replaced. */
public final class OutputGuard {

    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\d])\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d+)?|(?<![\\p{L}\\d])\\d+(?:\\.\\d+)?");

    private OutputGuard() {
    }

    static List<BigDecimal> numbers(String text) {
        List<BigDecimal> out = new ArrayList<>();
        Matcher m = NUMBER.matcher(text == null ? "" : text);
        while (m.find()) {
            out.add(new BigDecimal(m.group().replace(",", "")));
        }
        return out;
    }

    /** True when every number in the answer is found in what the tools returned or in the question, allowing for rounding to 0 or 2 places. */
    public static boolean grounded(String answer, String question, List<String> toolResults) {
        List<BigDecimal> known = new ArrayList<>(numbers(question));
        toolResults.forEach(r -> known.addAll(numbers(r)));
        return numbers(answer).stream().allMatch(n -> known.stream().anyMatch(k -> k.compareTo(n) == 0
                || k.setScale(2, RoundingMode.HALF_UP).compareTo(n) == 0 || (n.scale() <= 0 && k.setScale(0, RoundingMode.HALF_UP).compareTo(n) == 0)));
    }
}
