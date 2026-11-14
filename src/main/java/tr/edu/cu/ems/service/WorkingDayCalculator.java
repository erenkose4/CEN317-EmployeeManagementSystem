package tr.edu.cu.ems.service;

import java.time.LocalDate;

/** İki tarih arasındaki (uçlar dahil) iş günü sayısını hesaplar. */
public interface WorkingDayCalculator {

    int countWorkingDays(LocalDate startInclusive, LocalDate endInclusive);
}
