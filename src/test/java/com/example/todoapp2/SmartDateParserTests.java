package com.example.todoapp2;

import java.time.LocalDate;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class SmartDateParserTests {
    private final SmartDateParser parser = new SmartDateParser();

    @ParameterizedTest
    @CsvSource({
            "今日, 2026-11-30, 2026-11-30",
            "明日, 2026-12-31, 2027-01-01",
            "明後日, 2026-11-30, 2026-12-02",
            "あさって, 2026-11-30, 2026-12-02",
            "昨日, 2027-01-01, 2026-12-31",
            "3日後, 2026-11-30, 2026-12-03",
            "３日後, 2026-11-30, 2026-12-03",
            "0日後, 2026-11-30, 2026-11-30",
            "3日前, 2026-11-30, 2026-11-27",
            "来週金曜, 2026-11-30, 2026-12-11",
            "来週金曜日, 2026-12-06, 2026-12-11",
            "今週月曜, 2026-12-06, 2026-11-30",
            "再来週日曜, 2026-11-30, 2026-12-20",
            "来週金曜, 2026-12-31, 2027-01-08",
            "12月25日, 2026-11-30, 2026-12-25",
            "12月25日, 2026-12-26, 2027-12-25",
            "11月30日, 2026-11-30, 2026-11-30",
            "2月29日, 2026-11-30, 2028-02-29",
            "2月29日, 2099-03-01, 2104-02-29",
            "2028年2月29日, 2026-11-30, 2028-02-29",
            "2025年1月1日, 2026-11-30, 2025-01-01",
            "2028-02-29, 2026-11-30, 2028-02-29",
            "１２月２５日, 2026-11-30, 2026-12-25"
    })
    void parsesDatesAcrossWeekMonthYearAndLeapYearBoundaries(String input, String base, String expected) {
        assertThat(parser.parse(input, LocalDate.parse(base))).contains(LocalDate.parse(expected));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "未定", "13月1日", "2月30日", "2026年2月29日", "2026-02-29",
            "2026-13-01", "来週猫曜", "明日以降", "999999999999999999日後", "0000-01-01"})
    void rejectsUnsupportedAndImpossibleDates(String input) {
        assertThat(parser.parse(input, LocalDate.of(2026, 11, 30))).isEmpty();
    }
}
