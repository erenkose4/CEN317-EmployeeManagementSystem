package tr.edu.cu.ems.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class WeekendOnlyWorkingDayCalculatorTest {

    private final WorkingDayCalculator calc = new WeekendOnlyWorkingDayCalculator();

    @Test
    void countsOnlyWeekdays() {
        assertEquals(5, calc.countWorkingDays(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 16)), "Pzt-Cum");
        assertEquals(5, calc.countWorkingDays(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 18)), "Pzt-Paz");
        assertEquals(10, calc.countWorkingDays(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 23)), "iki hafta");
        assertEquals(2, calc.countWorkingDays(LocalDate.of(2026, 10, 9), LocalDate.of(2026, 10, 12)), "Cum-Pzt");
        assertEquals(1, calc.countWorkingDays(LocalDate.of(2026, 10, 7), LocalDate.of(2026, 10, 7)), "tek iş günü");
    }

    @Test
    void weekendOnlyAndReversedRangesHaveNoWorkingDays() {
        assertEquals(0, calc.countWorkingDays(LocalDate.of(2026, 10, 10), LocalDate.of(2026, 10, 11)), "Cmt-Paz");
        assertEquals(0, calc.countWorkingDays(LocalDate.of(2026, 10, 10), LocalDate.of(2026, 10, 10)), "tek Cumartesi");
        assertEquals(0, calc.countWorkingDays(LocalDate.of(2026, 10, 16), LocalDate.of(2026, 10, 12)), "ters aralık");
    }
}
