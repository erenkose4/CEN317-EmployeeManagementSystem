package tr.edu.cu.ems.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.Getter;
import org.hibernate.Hibernate;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Tüm entity'lerin ortak tabanı: kimlik, iyimser kilit (version) ve denetim zaman damgaları.
 *
 * <ul>
 *   <li>{@code id}: DB'deki GENERATED ALWAYS AS IDENTITY kolonu; uygulama değer atamaz.</li>
 *   <li>{@code version}: Aynı kaydı iki kullanıcı aynı anda güncellerse ikincisi
 *       OptimisticLockingFailureException alır (ör. aynı izin talebine çifte onay).</li>
 *   <li>{@code createdAt/updatedAt}: Spring Data Auditing doldurur (JpaAuditingConfig).</li>
 * </ul>
 */
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
@Getter
public abstract class BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    private Long version;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * Hibernate proxy'leriyle uyumlu eşitlik: kimlik (id) üzerinden, gerçek sınıf karşılaştırılarak.
     * Henüz kaydedilmemiş (id == null) iki farklı nesne asla eşit sayılmaz.
     * Erişimler getter üzerinden yapılır; böylece lazy proxy'ler doğru çalışır.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) {
            return false;
        }
        Long thisId = getId();
        return thisId != null && thisId.equals(((BaseEntity) o).getId());
    }

    /** Sabit hash: id kayıttan sonra değiştiği için HashSet içinde bozulmayı önler. */
    @Override
    public int hashCode() {
        return Hibernate.getClass(this).hashCode();
    }

    /** Lazy ilişkileri tetiklememek için bilerek yalnızca sınıf adı ve id içerir. */
    @Override
    public String toString() {
        return Hibernate.getClass(this).getSimpleName() + "#" + getId();
    }
}
