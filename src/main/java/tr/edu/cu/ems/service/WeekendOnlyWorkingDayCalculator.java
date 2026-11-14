package tr.edu.cu.ems.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

/**
 * Yalnızca hafta sonlarını (Cumartesi/Pazar) hariç tutar.
 *
 * <p>SINIRLAMA: Resmî tatiller sayılmaz. Türkiye'de dini bayramların tarihleri her yıl değiştiği
 * için sabit bir liste yazılmadı; tatil takvimi gerektiğinde bu arayüzün yeni bir gerçeklemesi
 * (ör. tatilleri DB'den okuyan) eklenip bu bean'in yerine geçirilir, service değişmez.
 */
@Component
public class WeekendOnlyWorkingDayCalculator implements WorkingDayCalculator {

    @Override
    public int countWorkingDays(LocalDate startInclusive, LocalDate endInclusive) {
        if (endInclusive.isBefore(startInclusive)) {
            return 0;
        }
        return (int) startInclusive.datesUntil(endInclusive.plusDays(1))
                .filter(d -> d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY)
                .count();
    }
}
