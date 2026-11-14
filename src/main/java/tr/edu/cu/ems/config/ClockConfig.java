package tr.edu.cu.ems.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Uygulama saati. "Bugün" kavramı iş saatine göre (Türkiye) belirlenir; sunucu UTC'de olsa bile
 * gece yarısı civarında yanlış güne düşmeyiz. Testlerde sabit bir Clock verilerek zaman dondurulur.
 */
@Configuration
public class ClockConfig {

    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Istanbul");

    @Bean
    Clock clock() {
        return Clock.system(BUSINESS_ZONE);
    }
}
