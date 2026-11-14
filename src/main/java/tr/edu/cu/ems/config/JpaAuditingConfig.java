package tr.edu.cu.ems.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** BaseEntity'deki @CreatedDate / @LastModifiedDate alanlarının otomatik doldurulmasını açar. */
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {
}
