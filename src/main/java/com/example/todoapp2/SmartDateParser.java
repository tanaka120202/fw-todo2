package com.example.todoapp2;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

@Service
public class SmartDateParser {
    public static final ZoneId ZONE = ZoneId.of("Asia/Tokyo");
    private static final Pattern DAYS = Pattern.compile("(\\d{1,6})日(後|前)");
    private static final Pattern WEEKDAY = Pattern.compile("(今週|来週|再来週)([月火水木金土日])曜(?:日)?");
    private static final Pattern MONTH_DAY = Pattern.compile("(?:(\\d{4})年)?(\\d{1,2})月(\\d{1,2})日");
    private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    public Optional<LocalDate> parse(String input, LocalDate baseDate) {
        if (input == null || input.length() > 100) return Optional.empty();
        String text = Normalizer.normalize(input, Normalizer.Form.NFKC).replaceAll("[\\s\\p{Z}]+", "");
        try {
            LocalDate date = switch (text) {
                case "今日" -> baseDate;
                case "明日" -> baseDate.plusDays(1);
                case "明後日", "あさって" -> baseDate.plusDays(2);
                case "昨日" -> baseDate.minusDays(1);
                default -> parsePattern(text, baseDate);
            };
            return date != null && date.getYear() >= 1 && date.getYear() <= 9999
                    ? Optional.of(date) : Optional.empty();
        } catch (DateTimeException | ArithmeticException invalid) {
            return Optional.empty();
        }
    }

    public Optional<LocalDate> parse(String input) {
        return parse(input, LocalDate.now(ZONE));
    }

    private LocalDate parsePattern(String text, LocalDate baseDate) {
        var days = DAYS.matcher(text);
        if (days.matches()) {
            int offset = Integer.parseInt(days.group(1));
            return baseDate.plusDays("後".equals(days.group(2)) ? offset : -offset);
        }
        var weekday = WEEKDAY.matcher(text);
        if (weekday.matches()) {
            int weeks = switch (weekday.group(1)) {
                case "来週" -> 1;
                case "再来週" -> 2;
                default -> 0;
            };
            DayOfWeek day = DayOfWeek.of("月火水木金土日".indexOf(weekday.group(2)) + 1);
            return baseDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .plusWeeks(weeks).with(TemporalAdjusters.nextOrSame(day));
        }
        var monthDay = MONTH_DAY.matcher(text);
        if (monthDay.matches()) {
            int month = Integer.parseInt(monthDay.group(2));
            int day = Integer.parseInt(monthDay.group(3));
            if (monthDay.group(1) != null) {
                return LocalDate.of(Integer.parseInt(monthDay.group(1)), month, day);
            }
            MonthDay target = MonthDay.of(month, day);
            for (int year = baseDate.getYear(); year <= Math.min(baseDate.getYear() + 8, 9999); year++) {
                if (target.isValidYear(year) && !target.atYear(year).isBefore(baseDate)) {
                    return target.atYear(year);
                }
            }
            return null;
        }
        return ISO_DATE.matcher(text).matches() ? LocalDate.parse(text) : null;
    }
}
