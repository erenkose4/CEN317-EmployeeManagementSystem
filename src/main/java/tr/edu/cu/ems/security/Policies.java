package tr.edu.cu.ems.security;

/**
 * Adlandırılmış yetkilendirme politikaları (ASP.NET'teki {@code [Authorize(Policy = "...")]}
 * karşılığı). Endpoint'ler SpEL metnini elle yazmaz, buradaki sabitleri kullanır:
 * <pre>
 *   &#64;PreAuthorize(Policies.EMPLOYEE_READ_ALL)
 *   &#64;GetMapping
 *   public ... listAll() { ... }
 * </pre>
 *
 * <p>İki tür politika vardır:
 * <ol>
 *   <li><b>İzin kapısı</b> - {@code hasAuthority('X')}: kullanıcının matristen gelen izni var mı?</li>
 *   <li><b>Kapsamlı (kaynak tabanlı)</b> - {@code @authz.canXxx(authentication, #param)}:
 *       izne ek olarak "bu kayıt benim mi / benim departmanımda mı / kendi kaydım değil mi?"
 *       sorusunu {@link AuthorizationPolicies} içinde yanıtlar. SpEL'deki {@code #param} adı,
 *       endpoint metodunun parametre adıyla AYNI olmalıdır (EndpointSecurityCoverageTest denetler).</li>
 * </ol>
 *
 * <p>Güvenlik ağı: Controller'daki her endpoint bu sınıftaki bir sabiti kullanmak zorundadır;
 * aksi halde {@code EndpointSecurityCoverageTest} derlemeyi kırar (unutulan endpoint = açık kapı).
 */
public final class Policies {

    private Policies() {
    }

    public static final String PUBLIC_ACCESS = "permitAll()";

    // ===================================================================== İZİN KAPILARI
    public static final String PROFILE_READ_OWN        = "hasAuthority('PROFILE_READ_OWN')";
    public static final String PROFILE_UPDATE_OWN      = "hasAuthority('PROFILE_UPDATE_OWN')";
    public static final String SALARY_READ_OWN         = "hasAuthority('SALARY_READ_OWN')";
    public static final String LEAVE_CREATE_OWN        = "hasAuthority('LEAVE_CREATE_OWN')";
    public static final String LEAVE_READ_OWN          = "hasAuthority('LEAVE_READ_OWN')";
    public static final String PERFORMANCE_READ_OWN    = "hasAuthority('PERFORMANCE_READ_OWN')";
    public static final String DEPARTMENT_LIST         = "hasAuthority('DEPARTMENT_LIST')";
    public static final String DEPARTMENT_MANAGE       = "hasAuthority('DEPARTMENT_MANAGE')";
    public static final String EMPLOYEE_READ_ALL       = "hasAuthority('EMPLOYEE_READ_ALL')";
    public static final String EMPLOYEE_CREATE         = "hasAuthority('EMPLOYEE_CREATE')";
    public static final String EMPLOYEE_UPDATE         = "hasAuthority('EMPLOYEE_UPDATE')";
    public static final String LEAVE_READ_ALL          = "hasAuthority('LEAVE_READ_ALL')";
    public static final String REPORT_COMPANY          = "hasAuthority('REPORT_COMPANY')";
    public static final String ACCOUNT_READ_ALL        = "hasAuthority('ACCOUNT_READ_ALL')";
    public static final String ACCOUNT_PASSWORD_RESET  = "hasAuthority('ACCOUNT_PASSWORD_RESET')";

    // ===================================================================== KAPSAMLI POLİTİKALAR
    // ---- çalışan / maaş / hesap  (parametre: #id = çalışan id)
    public static final String CAN_VIEW_EMPLOYEE          = "@authz.canViewEmployee(authentication, #id)";
    public static final String CAN_VIEW_SALARY            = "@authz.canViewSalary(authentication, #id)";
    public static final String CAN_UPDATE_SALARY          = "@authz.canUpdateSalary(authentication, #id)";
    public static final String CAN_TERMINATE_EMPLOYEE     = "@authz.canTerminateEmployee(authentication, #id)";
    public static final String CAN_ASSIGN_ROLES           = "@authz.canAssignRoles(authentication, #id)";
    public static final String CAN_CHANGE_ACCOUNT_STATUS  = "@authz.canChangeAccountStatus(authentication, #id)";

    // ---- departman kapsamı  (parametre: #departmentId)
    public static final String CAN_ACCESS_DEPARTMENT_EMPLOYEES = "@authz.canAccessDepartmentEmployees(authentication, #departmentId)";
    public static final String CAN_ACCESS_DEPARTMENT_LEAVES    = "@authz.canAccessDepartmentLeaves(authentication, #departmentId)";
    public static final String CAN_ACCESS_DEPARTMENT_REPORT    = "@authz.canAccessDepartmentReport(authentication, #departmentId)";

    public static final String CAN_GRANT_LEAVE = "@authz.canGrantLeave(authentication, #id)";
    public static final String REPORT_ACCESS = "hasAuthority('REPORT_COMPANY') or hasAuthority('REPORT_DEPARTMENT')";

    // ---- izin talebi  (parametre: #id = izin talebi id)
    public static final String CAN_VIEW_LEAVE                 = "@authz.canViewLeave(authentication, #id)";
    public static final String CAN_CANCEL_LEAVE               = "@authz.canCancelLeave(authentication, #id)";
    public static final String CAN_DECIDE_LEAVE_AS_MANAGER    = "@authz.canDecideLeaveAsManager(authentication, #id)";
    public static final String CAN_DECIDE_LEAVE_AS_HR         = "@authz.canDecideLeaveAsHr(authentication, #id)";

    // ---- performans  (#employeeId = değerlendirilen çalışan; #id = performans kaydı id)
    public static final String CAN_VIEW_PERFORMANCE           = "@authz.canViewPerformance(authentication, #employeeId)";
    public static final String CAN_WRITE_PERFORMANCE          = "@authz.canWritePerformance(authentication, #employeeId)";
    public static final String CAN_EDIT_PERFORMANCE_RECORD    = "@authz.canEditPerformanceRecord(authentication, #id)";
}
