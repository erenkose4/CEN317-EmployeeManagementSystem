package tr.edu.cu.ems.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.Column;
import jakarta.persistence.Version;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tr.edu.cu.ems.domain.entity.BaseEntity;
import tr.edu.cu.ems.domain.entity.Employee;
import tr.edu.cu.ems.domain.entity.LeaveRequest;

/**
 * Eşzamanlılık güvencesi iki parçaya dayanır: (1) entity'lerde gerçek bir @Version alanı,
 * (2) servisin her işlemi tek transaction içinde yapması. Testlerdeki sahte depo sürümü yansımayla
 * yönettiği için bu iki yapısal koşul ayrıca burada sabitlenir; biri bozulursa test kırılır.
 */
class OptimisticLockingConfigurationTest {

    @Test
    void entitiesCarryAVersionColumnForOptimisticLocking() throws Exception {
        Field version = BaseEntity.class.getDeclaredField("version");
        assertNotNull(version.getAnnotation(Version.class), "BaseEntity.version @Version taşımıyor: iyimser kilit YOK");
        assertTrue(version.getType() == Long.class || version.getType() == long.class);
        assertEquals(false, version.getAnnotation(Column.class).nullable(), "version kolonu NULL olabilir");

        // İzin talebi ve çalışan (bakiye) bu alanı miras alır.
        assertTrue(BaseEntity.class.isAssignableFrom(LeaveRequest.class));
        assertTrue(BaseEntity.class.isAssignableFrom(Employee.class));
        long versionFields = Arrays.stream(BaseEntity.class.getDeclaredFields())
                .filter(f -> f.isAnnotationPresent(Version.class)).count();
        assertEquals(1, versionFields, "tam bir @Version alanı olmalı");
    }

    @Test
    void everyStateChangingServiceOperationRunsInsideATransaction() {
        for (String name : new String[] {"createDraft", "submit", "decideAsManager", "decideAsHr", "cancel"}) {
            Method m = Arrays.stream(LeaveRequestService.class.getDeclaredMethods())
                    .filter(x -> x.getName().equals(name) && java.lang.reflect.Modifier.isPublic(x.getModifiers()))
                    .findFirst().orElseThrow(() -> new AssertionError("Metot yok: " + name));
            assertNotNull(m.getAnnotation(Transactional.class),
                    name + " @Transactional değil: kısmi güncelleme (durum yazıldı, bakiye yazılmadı) riski");
        }
    }
}
