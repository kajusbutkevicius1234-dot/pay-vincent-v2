package dev.paypop;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads "you got paid" lines. Plain Java, no Minecraft classes. */
public final class PayParser {
    private static final String AMT = "\\$?(?<amt>\\d[\\d,]*(?:\\.\\d+)?)\\s?(?<unit>[kKmMbBtT])?(?![A-Za-z0-9])";
    private static final String WHO = "(?<name>\\.?[A-Za-z0-9_]{1,16})";
    public static final List<String> DEFAULTS = List.of(
        "^(?:You(?:'ve| have)? )?(?:received|got) {amount} from {name}",
        "^{name} (?:has )?(?:paid|sent) you {amount}");

    public record Payment(String name, double amount) {}

    public static List<Pattern> compile(List<String> raw) {
        return raw.stream().map(s -> Pattern.compile(s.replace("{amount}", AMT).replace("{name}", WHO),
            Pattern.CASE_INSENSITIVE)).toList();
    }

    /** Returns who paid and how much, or null if the line is not a payment. */
    public static Payment parse(String line, List<Pattern> patterns) {
        String clean = line.replaceAll("§.", "").trim();
        for (Pattern p : patterns) {
            Matcher m = p.matcher(clean);
            if (!m.find()) continue;
            double v = Double.parseDouble(m.group("amt").replace(",", ""));
            String u = m.group("unit");
            if (u != null) v *= switch (u.toLowerCase()) {
                case "k" -> 1e3; case "m" -> 1e6; case "b" -> 1e9; default -> 1e12;
            };
            String name = p.pattern().contains("(?<name>") ? m.group("name") : "Someone";
            return new Payment(name, v);
        }
        return null;
    }
}
