package tr.edu.cu.ems.security;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import tr.edu.cu.ems.domain.enums.RoleName;

import static tr.edu.cu.ems.security.Permission.*;

/**
 * ROL → İZİN eşlemesi: sistemdeki TEK yetki matrisi. Endpoint'ler (Policies) ve kapsam
 * kontrolleri (AuthorizationPolicies) kararlarını buradaki izinlere göre verir; başka
 * yerde rol adı karşılaştırması yapılmaz.
 *
 * <pre>
 * YETKİ MATRİSİ  (sütunlar bir rolün ETKİN yetkileridir; EMPLOYEE tabanı dahil)
 *
 *   K     = yalnızca KENDİ kaydı
 *   D     = yalnızca YÖNETTİĞİ departman (departments.manager_id = kullanıcı)
 *   T     = TÜMÜ (şirket geneli)
 *   S     = sistem/hesap yönetimi
 *   k.h.  = "kendisi hariç": kişi kendi kaydı üzerinde bu işlemi yapamaz (görevler ayrılığı)
 *   -     = yetki yok (varsayılan: reddet)
 *
 *   İŞLEM                                   | ÇALIŞAN | DEPT.YÖNETİCİSİ | HR       | SİSTEM ADMİN
 *   ----------------------------------------+---------+-----------------+----------+-------------
 *   Profil görüntüleme                      | K       | K, D (maaşsız)  | K, T     | K
 *   Profil güncelleme (kısıtlı alanlar)     | K       | K               | K        | K
 *   Maaş görüntüleme                        | K       | K               | K, T     | K
 *   Maaş güncelleme                         | -       | -               | T (k.h.) | -
 *   Çalışan oluşturma / İK verisi güncelleme| -       | -               | T        | -
 *   Çalışanı işten çıkarma                  | -       | -               | T (k.h.) | -
 *   Departman listesi (yalnızca adlar)      | T       | T               | T        | T
 *   Departman oluşturma/güncelleme/yönetici | -       | -               | T        | -
 *   İzin talebi oluşturma / iptal           | K       | K               | K        | K
 *   İzin talebi görüntüleme                 | K       | K, D            | K, T     | K
 *   İzin 1. kademe onay/ret (yönetici)      | -       | D (k.h.)        | -        | -
 *   İzin 2. kademe onay/ret (İK)            | -       | -               | T (k.h.) | -
 *   Performans kaydı görüntüleme            | K       | K, D            | K, T     | K
 *   Performans kaydı oluşturma/güncelleme   | -       | D (k.h.)        | T (k.h.) | -
 *   Rapor / dashboard                       | -       | D               | T        | -
 *   Hesap listesi (kimlik/durum/roller)     | -       | -               | -        | S
 *   Hesap aktif/askıya alma                 | -       | -               | -        | S (k.h.)
 *   Parola sıfırlama                        | -       | -               | -        | S
 *   Rol atama / çıkarma                     | -       | -               | -        | S (k.h.)
 *
 *   Bilinçli kararlar:
 *   - SİSTEM ADMİN maaş, izin onayı, performans ve İK verisini GÖREMEZ (en az yetki ilkesi).
 *   - HR rol atayamaz; yetki yükseltme yalnızca SİSTEM ADMİN'dedir ve kendi rolünü değiştiremez.
 *   - Kimse kendi izin talebini onaylayamaz, kendi performansını değerlendiremez,
 *     HR kendi maaşını değiştiremez. Yöneticinin kendi talebi İK'ya, İK'nın talebi başka bir İK'ya gider.
 *   - "D" kapsamı rol ile BİRLİKTE gerçek yöneticilik ister: DEPARTMENT_MANAGER rolüne sahip
 *     olmak yetmez, kullanıcı departments.manager_id olarak da kayıtlı olmalıdır.
 *   - Rol ve departman kapsamı her istekte yenilenir; parola/durum değişikliği eski oturumları kapatır.
 * </pre>
 */
public final class RolePermissionMatrix {

    private static final Map<RoleName, Set<Permission>> ADDITIONAL = new EnumMap<>(RoleName.class);

    static {
        // Temel: her kullanıcı (HR ve Sistem Admin dahil) aynı zamanda bir çalışandır.
        ADDITIONAL.put(RoleName.EMPLOYEE, EnumSet.of(
                PROFILE_READ_OWN, PROFILE_UPDATE_OWN, SALARY_READ_OWN, DEPARTMENT_LIST,
                LEAVE_CREATE_OWN, LEAVE_READ_OWN, LEAVE_CANCEL_OWN,
                PERFORMANCE_READ_OWN));

        ADDITIONAL.put(RoleName.DEPARTMENT_MANAGER, EnumSet.of(
                EMPLOYEE_READ_DEPARTMENT,
                LEAVE_READ_DEPARTMENT, LEAVE_DECIDE_MANAGER,
                PERFORMANCE_READ_DEPARTMENT, PERFORMANCE_WRITE_DEPARTMENT,
                REPORT_DEPARTMENT));

        ADDITIONAL.put(RoleName.HR, EnumSet.of(
                EMPLOYEE_READ_ALL, EMPLOYEE_CREATE, EMPLOYEE_UPDATE, EMPLOYEE_TERMINATE,
                SALARY_READ_ALL, SALARY_UPDATE,
                DEPARTMENT_MANAGE,
                LEAVE_READ_ALL, LEAVE_DECIDE_HR,
                PERFORMANCE_READ_ALL, PERFORMANCE_WRITE_ALL,
                REPORT_COMPANY));

        ADDITIONAL.put(RoleName.SYSTEM_ADMIN, EnumSet.of(
                ACCOUNT_READ_ALL, ACCOUNT_STATUS_MANAGE, ACCOUNT_PASSWORD_RESET,
                ROLE_ASSIGN));
    }

    private RolePermissionMatrix() {
    }

    /** Bir rolün YALNIZCA kendine özgü (EMPLOYEE tabanı hariç) izinleri. */
    public static Set<Permission> additionalPermissionsOf(RoleName role) {
        return Collections.unmodifiableSet(ADDITIONAL.get(role));
    }

    /** Bir rolün etkin izinleri: EMPLOYEE tabanı + rolün kendi izinleri (matristeki sütun). */
    public static Set<Permission> effectivePermissionsOf(RoleName role) {
        return permissionsOf(EnumSet.of(role));
    }

    /**
     * Rol kümesinin birleşik izinleri. EMPLOYEE tabanı her zaman dahildir: sistemdeki her
     * hesap bir çalışandır, rol kaydı eksik olsa bile en düşük yetki seviyesi korunur.
     */
    public static Set<Permission> permissionsOf(Collection<RoleName> roles) {
        Set<Permission> result = EnumSet.copyOf(ADDITIONAL.get(RoleName.EMPLOYEE));
        for (RoleName role : roles) {
            result.addAll(ADDITIONAL.get(role));
        }
        return Collections.unmodifiableSet(result);
    }
}
