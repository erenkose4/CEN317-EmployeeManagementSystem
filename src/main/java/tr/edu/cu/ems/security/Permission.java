package tr.edu.cu.ems.security;

/**
 * Sistemdeki en küçük yetki birimleri (eylem + kapsam). Roller bu izinlerin kümesidir
 * ({@link RolePermissionMatrix}); endpoint'ler rol adına değil İZİN'e bakar. Böylece
 * "hangi rol ne yapabilir" kararı tek yerde (matriste) durur.
 *
 * <p>Adlandırma: {@code <KAYNAK>_<EYLEM>_<KAPSAM>}. Kapsam soneki:
 * OWN = yalnızca kendi kaydı, DEPARTMENT = yalnızca yönettiği departman, ALL = tümü.
 */
public enum Permission {

    // ---- Her çalışanın sahip olduğu temel izinler (EMPLOYEE tabanı)
    PROFILE_READ_OWN(Scope.OWN, "Kendi profilini görüntüleme"),
    PROFILE_UPDATE_OWN(Scope.OWN, "Kendi profilinde izin verilen alanları güncelleme"),
    SALARY_READ_OWN(Scope.OWN, "Kendi maaşını görüntüleme"),
    DEPARTMENT_LIST(Scope.ALL, "Departman adlarını listeleme (yalnızca referans verisi)"),
    LEAVE_CREATE_OWN(Scope.OWN, "Kendi adına izin talebi oluşturma"),
    LEAVE_READ_OWN(Scope.OWN, "Kendi izin taleplerini görüntüleme"),
    LEAVE_CANCEL_OWN(Scope.OWN, "Kendi izin talebini iptal etme"),
    PERFORMANCE_READ_OWN(Scope.OWN, "Kendi performans kayıtlarını görüntüleme"),

    // ---- Departman yöneticisi
    EMPLOYEE_READ_DEPARTMENT(Scope.DEPARTMENT, "Yönettiği departmanın çalışanlarını görüntüleme (maaşsız)"),
    LEAVE_READ_DEPARTMENT(Scope.DEPARTMENT, "Yönettiği departmanın izin taleplerini görüntüleme"),
    LEAVE_DECIDE_MANAGER(Scope.DEPARTMENT, "İzin talebinde 1. kademe (yönetici) onay/ret"),
    PERFORMANCE_READ_DEPARTMENT(Scope.DEPARTMENT, "Yönettiği departmanın performans kayıtlarını görüntüleme"),
    PERFORMANCE_WRITE_DEPARTMENT(Scope.DEPARTMENT, "Yönettiği departman çalışanları için performans kaydı yazma"),
    REPORT_DEPARTMENT(Scope.DEPARTMENT, "Yönettiği departmanın raporlarını görüntüleme"),

    // ---- İnsan Kaynakları
    EMPLOYEE_READ_ALL(Scope.ALL, "Tüm çalışan kayıtlarını görüntüleme"),
    EMPLOYEE_CREATE(Scope.ALL, "Çalışan kaydı oluşturma"),
    EMPLOYEE_UPDATE(Scope.ALL, "Çalışanın İK verilerini güncelleme"),
    EMPLOYEE_TERMINATE(Scope.ALL, "Çalışanı işten çıkarma"),
    SALARY_READ_ALL(Scope.ALL, "Tüm çalışanların maaşlarını görüntüleme"),
    SALARY_UPDATE(Scope.ALL, "Maaş güncelleme"),
    DEPARTMENT_MANAGE(Scope.ALL, "Departman oluşturma/güncelleme ve yönetici atama"),
    LEAVE_READ_ALL(Scope.ALL, "Tüm izin taleplerini görüntüleme"),
    LEAVE_DECIDE_HR(Scope.ALL, "İzin talebinde 2. kademe (İK) onay/ret"),
    PERFORMANCE_READ_ALL(Scope.ALL, "Tüm performans kayıtlarını görüntüleme"),
    PERFORMANCE_WRITE_ALL(Scope.ALL, "Herhangi bir çalışan için performans kaydı yazma"),
    REPORT_COMPANY(Scope.ALL, "Şirket geneli raporları görüntüleme"),

    // ---- Sistem yöneticisi (hesap ve yetki yönetimi; İK/maaş/izin verisine erişim YOK)
    ACCOUNT_READ_ALL(Scope.SYSTEM, "Hesap listesini (kimlik, durum, roller) görüntüleme"),
    ACCOUNT_STATUS_MANAGE(Scope.SYSTEM, "Hesabı aktif/askıya alma"),
    ACCOUNT_PASSWORD_RESET(Scope.SYSTEM, "Parola sıfırlama"),
    ROLE_ASSIGN(Scope.SYSTEM, "Kullanıcılara rol atama/rol çıkarma");

    /** İznin etki alanı. */
    public enum Scope { OWN, DEPARTMENT, ALL, SYSTEM }

    private final Scope scope;
    private final String description;

    Permission(Scope scope, String description) {
        this.scope = scope;
        this.description = description;
    }

    public Scope getScope() {
        return scope;
    }

    public String getDescription() {
        return description;
    }
}
