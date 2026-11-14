package tr.edu.cu.ems.service;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import tr.edu.cu.ems.domain.entity.BaseEntity;
import tr.edu.cu.ems.domain.entity.Department;
import tr.edu.cu.ems.domain.entity.Employee;
import tr.edu.cu.ems.domain.entity.LeaveRequest;
import tr.edu.cu.ems.domain.entity.Role;
import tr.edu.cu.ems.domain.enums.EmploymentStatus;
import tr.edu.cu.ems.domain.enums.LeaveStatus;
import tr.edu.cu.ems.domain.enums.LeaveType;
import tr.edu.cu.ems.domain.enums.RoleName;
import tr.edu.cu.ems.repository.EmployeeRepository;
import tr.edu.cu.ems.repository.LeaveRequestRepository;

/**
 * Servis testleri için sahte dünya: departmanlar, kişiler ve veritabanını taklit eden depolar.
 * Mockito kullanılmaz; arayüzler {@link Proxy} ile sahtelenir.
 *
 * <p>{@link VersionedLeaveStore}, DB'nin iyimser kilit davranışını taklit eder: her okuma kaydın
 * BAĞIMSIZ bir kopyasını verir (ayrı transaction gibi) ve yazma, kopyanın sürümü kayıtlı sürümle
 * uyuşmuyorsa {@code ObjectOptimisticLockingFailureException} fırlatır; tıpkı
 * {@code UPDATE ... WHERE id=? AND version=?} komutunun 0 satır etkilemesi gibi.
 */
final class LeaveTestWorld {

    static final long IT = 10, HRD = 20, FIN = 30;
    static final LocalDate TODAY = LocalDate.of(2026, 10, 7);      // Çarşamba
    static final LocalDate MON = LocalDate.of(2026, 10, 12);       // gelecek hafta Pazartesi
    static final LocalDate FRI = LocalDate.of(2026, 10, 16);       // gelecek hafta Cuma  -> 5 iş günü

    final Clock clock = Clock.fixed(Instant.parse("2026-10-07T09:00:00Z"), ZoneId.of("Europe/Istanbul"));

    final Role employeeRole = role(RoleName.EMPLOYEE, 1);
    final Role managerRole = role(RoleName.DEPARTMENT_MANAGER, 2);
    final Role hrRole = role(RoleName.HR, 3);
    final Role adminRole = role(RoleName.SYSTEM_ADMIN, 4);

    final Department it = department("IT", IT);     // yöneticisi VAR (mert)
    final Department hrd = department("HRD", HRD);  // yöneticisi YOK
    final Department fin = department("FIN", FIN);  // yöneticisi VAR (fiona)

    final Employee elif = employee(1, "elif", it, 5, employeeRole);                 // IT çalışanı, bakiye 5
    final Employee colleague = employee(2, "can", it, 14, employeeRole);            // IT çalışanı
    final Employee ayse = employee(3, "ayse", hrd, 14, employeeRole);               // HRD çalışanı (yönetici yok)
    final Employee mert = employee(4, "mert", it, 14, employeeRole, managerRole);   // IT yöneticisi
    final Employee fiona = employee(5, "fiona", fin, 14, employeeRole, managerRole);// FIN yöneticisi
    final Employee hakan = employee(6, "hakan", hrd, 14, employeeRole, hrRole);     // İK
    final Employee hale = employee(7, "hale", hrd, 14, employeeRole, hrRole);       // başka bir İK
    final Employee admin = employee(8, "sena", it, 14, employeeRole, adminRole);    // Sistem Admin
    /** DEPARTMENT_MANAGER rolü var ama departments.manager_id olarak kayıtlı DEĞİL. */
    final Employee fakeManager = employee(9, "fake", it, 14, employeeRole, managerRole);

    final Map<Long, Employee> employees = new HashMap<>();
    final VersionedLeaveStore store = new VersionedLeaveStore();
    final LeaveRequestService service;

    LeaveTestWorld() {
        for (Employee e : new Employee[] {elif, colleague, ayse, mert, fiona, hakan, hale, admin, fakeManager}) {
            employees.put(e.getId(), e);
        }
        it.assignManager(mert);
        fin.assignManager(fiona);
        service = new LeaveRequestService(store.repository(), employeeRepository(),
                new WeekendOnlyWorkingDayCalculator(), clock);
    }

    // ------------------------------------------------------------------ senaryo kısayolları

    static CreateLeaveCommand week(LeaveType type) {
        return new CreateLeaveCommand(type, MON, FRI, "test");
    }

    long draft(Employee owner, LeaveType type, LocalDate start, LocalDate end) {
        return service.createDraft(owner.getId(), new CreateLeaveCommand(type, start, end, null)).id();
    }

    /** Pazartesi-Cuma (5 iş günü) yıllık izin taslağı. */
    long annualWeekDraft(Employee owner) {
        return draft(owner, LeaveType.ANNUAL, MON, FRI);
    }

    long submitted(Employee owner) {
        long id = annualWeekDraft(owner);
        service.submit(owner.getId(), id);
        return id;
    }

    LeaveRequest stored(long id) {
        return store.committed(id);
    }

    LeaveStatus statusOf(long id) {
        return stored(id).getStatus();
    }

    // ------------------------------------------------------------------ nesne kurucuları

    private static Role role(RoleName name, long id) {
        Role r = new Role(name, name.name());
        Reflect.setId(r, id);
        return r;
    }

    private static Department department(String code, long id) {
        Department d = new Department(code, code + " departmanı");
        Reflect.setId(d, id);
        return d;
    }

    private static Employee employee(long id, String name, Department dept, int balance, Role... roles) {
        Employee e = new Employee("E-" + id, name, "Test", name + "@ems.local", "hash", "Uzman", dept,
                LocalDate.of(2024, 1, 15), new BigDecimal("50000"));
        e.setAnnualLeaveBalance(balance);
        for (Role r : roles) {
            e.addRole(r);
        }
        Reflect.setId(e, id);
        return e;
    }

    private EmployeeRepository employeeRepository() {
        return proxy(EmployeeRepository.class, (method, args) -> switch (method.getName()) {
            case "findById" -> Optional.ofNullable(employees.get((Long) args[0]));
            default -> throw new UnsupportedOperationException("EmployeeRepository." + method.getName());
        });
    }

    // ------------------------------------------------------------------ sürümlü sahte depo

    final class VersionedLeaveStore {
        private final Map<Long, LeaveRequest> committed = new HashMap<>();
        private long nextId = 1000;

        /** Ayarlanırsa, findById çağıran tüm iş parçacıkları burada buluşur (yarış koşulu için). */
        volatile CyclicBarrier loadBarrier;
        /** Ayarlanırsa bir SONRAKİ saveAndFlush bu istisnayla patlar (DB hatasını taklit eder). */
        volatile RuntimeException failNextFlush;

        LeaveRequestRepository repository() {
            return proxy(LeaveRequestRepository.class, (method, args) -> switch (method.getName()) {
                case "findById" -> findById((Long) args[0]);
                case "saveAndFlush" -> saveAndFlush((LeaveRequest) args[0]);
                // Gerçek JPA'da yönetilen bir entity için save() HEMEN yazmaz; çakışma commit anında,
                // servisin DIŞINDA patlar. Burada da yazılmaz ve sürüm kontrolü yapılmaz: servis yanlışlıkla
                // save()'e dönerse eşzamanlılık testleri bunu yakalar.
                case "save" -> save((LeaveRequest) args[0]);
                case "countOverlapping" -> countOverlapping((Long) args[0], (LocalDate) args[1],
                        (LocalDate) args[2], (Collection<?>) args[3], (Long) args[4]);
                default -> throw new UnsupportedOperationException("LeaveRequestRepository." + method.getName());
            });
        }

        /** Kayıtlı (commit edilmiş) durumun kopyası; testlerin doğrulaması içindir. */
        synchronized LeaveRequest committed(long id) {
            return Reflect.copy(Objects.requireNonNull(committed.get(id), "kayıt yok: " + id));
        }

        private Optional<LeaveRequest> findById(Long id) {
            LeaveRequest copy;
            synchronized (this) {
                LeaveRequest row = committed.get(id);
                copy = row == null ? null : Reflect.copy(row);
            }
            CyclicBarrier barrier = loadBarrier;
            if (barrier != null) {
                try {
                    barrier.await(5, TimeUnit.SECONDS);   // her iki işlem de eski sürümü okuduktan SONRA devam et
                } catch (Exception e) {
                    throw new IllegalStateException("Yarış koşulu bariyeri tamamlanamadı", e);
                }
            }
            return Optional.ofNullable(copy);
        }

        private synchronized LeaveRequest save(LeaveRequest entity) {
            return entity.getId() == null ? saveAndFlush(entity) : entity;
        }

        private synchronized LeaveRequest saveAndFlush(LeaveRequest entity) {
            RuntimeException injected = failNextFlush;
            if (injected != null) {
                failNextFlush = null;
                throw injected;
            }
            if (entity.getId() == null) {                       // INSERT
                Reflect.set(entity, "id", nextId++);
                Reflect.set(entity, "version", 0L);
                committed.put(entity.getId(), Reflect.copy(entity));
                return entity;
            }
            LeaveRequest row = committed.get(entity.getId());   // UPDATE ... WHERE id=? AND version=?
            if (!Objects.equals(entity.getVersion(), row.getVersion())) {
                throw new ObjectOptimisticLockingFailureException(LeaveRequest.class, entity.getId());
            }
            Reflect.set(entity, "version", row.getVersion() + 1);
            committed.put(entity.getId(), Reflect.copy(entity));
            return entity;
        }

        private synchronized long countOverlapping(Long employeeId, LocalDate start, LocalDate end,
                                                   Collection<?> statuses, Long excludeId) {
            return committed.values().stream()
                    .filter(r -> r.getEmployee().getId().equals(employeeId))
                    .filter(r -> !r.getId().equals(excludeId))
                    .filter(r -> statuses.contains(r.getStatus()))
                    .filter(r -> !r.getStartDate().isAfter(end) && !r.getEndDate().isBefore(start))
                    .count();
        }
    }

    // ------------------------------------------------------------------ yansıma ve proxy yardımcıları

    @FunctionalInterface
    private interface Handler {
        Object handle(java.lang.reflect.Method method, Object[] args) throws Throwable;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Handler handler) {
        InvocationHandler h = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> "Sahte " + type.getSimpleName();
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> proxy == args[0];
                };
            }
            try {
                return handler.handle(method, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        };
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, h);
    }

    static final class Reflect {
        private Reflect() {
        }

        static void setId(BaseEntity entity, long id) {
            set(entity, "id", id);
            set(entity, "version", 0L);
        }

        static void set(Object target, String field, Object value) {
            for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(field);
                    f.setAccessible(true);
                    f.set(target, value);
                    return;
                } catch (NoSuchFieldException ignored) {
                    // üst sınıfta ara
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
            throw new IllegalArgumentException("Alan yok: " + field);
        }

        /** Tüm alanları (üst sınıflar dahil) kopyalanan sığ kopya; ilişkili nesneler paylaşılır. */
        @SuppressWarnings("unchecked")
        static <T> T copy(T source) {
            try {
                Constructor<?> ctor = source.getClass().getDeclaredConstructor();
                ctor.setAccessible(true);
                T copy = (T) ctor.newInstance();
                for (Class<?> c = source.getClass(); c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(f.getModifiers())) {
                            f.setAccessible(true);
                            f.set(copy, f.get(source));
                        }
                    }
                }
                return copy;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    static void suspend(Employee e) {
        e.setStatus(EmploymentStatus.SUSPENDED);
    }
}
