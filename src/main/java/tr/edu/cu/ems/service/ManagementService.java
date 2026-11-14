package tr.edu.cu.ems.service;

import static tr.edu.cu.ems.service.ManagementInputs.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tr.edu.cu.ems.security.*;
import tr.edu.cu.ems.domain.enums.*;

@Service
@Transactional(readOnly=true)
public class ManagementService {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    private final ActivityService activity;
    private final Clock clock;
    private DatabaseOperationContext databaseContext;
    @org.springframework.beans.factory.annotation.Autowired
    public void setDatabaseContext(DatabaseOperationContext context){this.databaseContext=context;}
    public ManagementService(JdbcTemplate db, PasswordEncoder encoder, ActivityService activity, Clock clock) {
        this.db=db; this.encoder=encoder; this.activity=activity; this.clock=clock;
    }
    static final String PROFILE = "select e.id,e.employee_number,e.first_name,e.last_name,e.first_name||' '||e.last_name as full_name,e.email,e.job_title,e.department_id,d.name as department_name,e.hire_date,e.termination_date,e.status,e.phone,e.bio,e.version from employees e join departments d on d.id=e.department_id ";
    private LocalDate today(){return LocalDate.now(clock);}
    public List<Map<String,Object>> query(String sql,Object... args) {
        return db.queryForList(sql,args).stream().map(row -> {
            Map<String,Object> out=new LinkedHashMap<>();
            row.forEach((k,v)-> {
                StringBuilder key=new StringBuilder(); boolean upper=false;
                for(char c:k.toCharArray()) {if(c=='_'){upper=true;continue;}key.append(upper?Character.toUpperCase(c):c);upper=false;}
                Object value=v;
                if(v instanceof java.sql.Date d)value=d.toLocalDate().toString();
                if(v instanceof java.sql.Timestamp t)value=t.toInstant().toString();
                if(v instanceof java.sql.Array a)try{value=Arrays.asList((Object[])a.getArray());}catch(Exception e){throw new IllegalStateException(e);}
                out.put(key.toString(),value);
            });return out;
        }).toList();
    }
    private Map<String,Object> one(String sql,Object... args) {
        var rows=query(sql,args);if(rows.isEmpty())throw new ManagementException(404,"Kayıt bulunamadı.");return rows.getFirst();
    }
    private Map<String,Object> locked(Long id) {return one("select id,version,status,department_id,hire_date from employees where id=? for update",id);}
    private void version(Map<String,Object> row,Long expected) {
        if(expected==null||((Number)row.get("version")).longValue()!=expected)throw new ManagementException(409,"Bu kayıt değişti. Listeyi yenileyip tekrar deneyin.");
    }
    private void require(boolean test,String message){if(!test)throw new ManagementException(422,message);}
    private void notSelf(Long actor,Long target){if(actor.equals(target))throw new ManagementException(403,"Kendi kaydınızda bu işlemi yapamazsınız.");}
    private String text(String s){return s==null?"":s.strip();}
    private Long id(String sql,Object... args){return db.queryForObject(sql,Long.class,args);}
    private int count(String sql,Object... args){return db.queryForObject(sql,Integer.class,args);}
    private void globalLock(){db.execute("select pg_advisory_xact_lock(31714001)");db.update("update database_guard set revision=revision+1 where id=1");}
    public Map<String,Object> employee(Long id){return one(PROFILE+"where e.id=?",id);}
    public Map<String,Object> employees(String search,String status,Long department,int page,int size) {
        int p=Math.max(0,page),s=Math.max(1,Math.min(size,50));
        String where="where (?='' or lower(e.first_name||' '||e.last_name||' '||e.email||' '||e.employee_number) like ?) and (?='' or e.status=?) and (?=0 or e.department_id=?) ";
        String q=text(search).toLowerCase(Locale.ROOT),st=text(status);long dep=department==null?0:department;
        Object[] args={q,"%"+q+"%",st,st,dep,dep};
        List<Object> all=new ArrayList<>(Arrays.asList(args));all.add(s);all.add((long)p*s);
        return Map.of("items",query(PROFILE+where+"order by e.id desc limit ? offset ?",all.toArray()),
            "total",count("select count(*) from employees e "+where,args),"page",p,"size",s);
    }
    public List<Map<String,Object>> career(Long id) {
        employee(id);return query("select h.id,h.department_id,d.name as department_name,h.job_title,h.effective_date,h.reason,h.created_at from career_history h join departments d on d.id=h.department_id where employee_id=? order by effective_date desc,h.id desc",id);
    }
    @Transactional
    public Map<String,Object> createEmployee(Long actor,EmployeeInput in) {
        require(in.salary()!=null&&in.password()!=null,"İlk maaş ve en az 12 karakterli başlangıç parolası gereklidir.");
        password(in.password()); require(!in.hireDate().isAfter(today()),"İşe giriş tarihi gelecekte olamaz.");
        one("select id from departments where id=?",in.departmentId());
        Long eid=id("insert into employees(employee_number,first_name,last_name,email,password_hash,job_title,department_id,hire_date,salary) values(?,?,?,?,?,?,?,?,?) returning id",
            "E-"+UUID.randomUUID().toString().substring(0,12).toUpperCase(Locale.ROOT),text(in.firstName()),text(in.lastName()),text(in.email()).toLowerCase(Locale.ROOT),encoder.encode(in.password()),text(in.jobTitle()),in.departmentId(),in.hireDate(),in.salary());
        db.update("insert into employee_roles select ?,id from roles where name='EMPLOYEE'",eid);
        db.update("insert into career_history(employee_id,department_id,job_title,effective_date,reason,actor_id) values(?,?,?,?,?,?)",eid,in.departmentId(),text(in.jobTitle()),in.hireDate(),"İşe giriş",actor);
        db.update("insert into salary_history(employee_id,amount,effective_date,reason,actor_id) values(?,?,?,?,?)",eid,in.salary(),in.hireDate(),"İlk ücret",actor);
        activity.audit(actor,"CAREER","EMPLOYEE_CREATED",eid,"Çalışan kaydı oluşturuldu.");activity.notify(eid,"EMS'ye hoş geldiniz","Profilinizi ve izinlerinizi ana sayfadan takip edebilirsiniz.");return employee(eid);
    }
    @Transactional
    public Map<String,Object> updateEmployee(Long actor,Long eid,EmployeeInput in) {
        globalLock();var row=locked(eid);version(row,in.version());require(!"TERMINATED".equals(row.get("status")),"İşten ayrılmış kaydı düzenleyemezsiniz.");
        require(!in.hireDate().isAfter(today()),"İşe giriş tarihi gelecekte olamaz.");
        var old=employee(eid);require(in.hireDate().toString().equals(old.get("hireDate")),"İşe giriş tarihi sonradan değiştirilemez.");
        one("select id from departments where id=?",in.departmentId());
        boolean move=((Number)row.get("departmentId")).longValue()!=in.departmentId();
        if(move) {
            require(count("select count(*) from departments where manager_id=?",eid)==0,"Önce çalışanın departman yöneticiliğini kaldırın.");
            require(count("select count(*) from leave_requests where employee_id=? and status in ('PENDING_MANAGER_APPROVAL','PENDING_HR_APPROVAL')",eid)==0,"Bekleyen izin talepleri sonuçlanmadan departman değiştirilemez.");
        }
        db.update("update employees set first_name=?,last_name=?,email=?,job_title=?,department_id=?,version=version+1,updated_at=now() where id=?",text(in.firstName()),text(in.lastName()),text(in.email()).toLowerCase(Locale.ROOT),text(in.jobTitle()),in.departmentId(),eid);
        if(move||!text(in.jobTitle()).equals(old.get("jobTitle"))) {
            require(!text(in.reason()).isEmpty(),"Departman veya unvan değişikliği için gerekçe zorunludur.");
            db.update("insert into career_history(employee_id,department_id,job_title,effective_date,reason,actor_id) values(?,?,?,?,?,?)",eid,in.departmentId(),text(in.jobTitle()),today(),text(in.reason()),actor);
            activity.notify(eid,"Görev bilgileriniz güncellendi","Departman veya unvan değişikliğinizi profilinizden görebilirsiniz.");
        }
        activity.audit(actor,"CAREER","EMPLOYEE_UPDATED",eid,"Çalışan bilgileri güncellendi.");return employee(eid);
    }
    private void protectLastAdmin(Long eid) {
        if(count("select count(*) from employee_roles er join roles r on r.id=er.role_id where er.employee_id=? and r.name='SYSTEM_ADMIN'",eid)>0)
            require(count("select count(*) from employees e join employee_roles er on er.employee_id=e.id join roles r on r.id=er.role_id where e.status='ACTIVE' and r.name='SYSTEM_ADMIN' and e.id<>?",eid)>0,"Son aktif sistem admini devre dışı bırakılamaz.");
    }
    @Transactional
    public Map<String,Object> terminate(Long actor,Long eid,TerminationInput in) {
        notSelf(actor,eid);globalLock();var row=locked(eid);version(row,in.version());protectLastAdmin(eid);
        require(!in.date().isAfter(today())&&!in.date().isBefore(LocalDate.parse(row.get("hireDate").toString())),"Ayrılış tarihi işe girişten önce veya gelecekte olamaz.");
        require(count("select count(*) from departments where manager_id=?",eid)==0,"Önce departman yöneticiliğini kaldırın.");
        require(count("select count(*) from leave_requests where employee_id=? and (status in ('PENDING_MANAGER_APPROVAL','PENDING_HR_APPROVAL') or (status='APPROVED' and end_date>=?))",eid,today())==0,"Önce bekleyen ve gelecek onaylı izinleri sonuçlandırın/iptal edin.");
        db.update("update employees set status='TERMINATED',termination_date=?,auth_version=auth_version+1,version=version+1,updated_at=now() where id=?",in.date(),eid);
        activity.audit(actor,"CAREER","EMPLOYEE_TERMINATED",eid,"İşten ayrılış: "+text(in.reason()));return employee(eid);
    }
    public List<Map<String,Object>> departments() {
        return query("select d.id,d.code,d.name,d.description,d.manager_id,m.first_name||' '||m.last_name as manager_name,d.version,(select count(*) from employees e where e.department_id=d.id and e.status<>'TERMINATED') as employee_count from departments d left join employees m on m.id=d.manager_id order by d.name");
    }
    @Transactional
    public Map<String,Object> saveDepartment(Long actor,Long did,DepartmentInput in) {
        if(did==null)did=id("insert into departments(code,name,description) values(?,?,?) returning id",in.code(),text(in.name()),text(in.description()));
        else {version(one("select version from departments where id=? for update",did),in.version());db.update("update departments set code=?,name=?,description=?,version=version+1,updated_at=now() where id=?",in.code(),text(in.name()),text(in.description()),did);}
        activity.audit(actor,"CAREER","DEPARTMENT_SAVED",null,"Departman bilgileri kaydedildi.");return Map.of("id",did);
    }
    @Transactional
    public Map<String,Object> assignManager(Long actor,Long did,ManagerInput in) {
        globalLock();version(one("select version from departments where id=? for update",did),in.version());
        if(in.employeeId()!=null) {
            var employee=locked(in.employeeId());require(((Number)employee.get("departmentId")).longValue()==did&&"ACTIVE".equals(employee.get("status")),"Yönetici bu departmanın aktif çalışanı olmalıdır.");
            require(count("select count(*) from employee_roles er join roles r on r.id=er.role_id where er.employee_id=? and r.name='DEPARTMENT_MANAGER'",in.employeeId())>0,"Önce sistem admini bu kişiye departman yöneticisi rolü vermelidir.");
        }
        db.update("update departments set manager_id=?,version=version+1,updated_at=now() where id=?",in.employeeId(),did);
        activity.audit(actor,"CAREER","MANAGER_ASSIGNED",null,"Departman yöneticisi güncellendi.");return Map.of("id",did);
    }
    public Map<String,Object> salary(Long eid) {
        var e=one("select salary,version from employees where id=?",eid);
        var hist=query("select h.id,h.amount,h.effective_date,h.reason,h.created_at,a.first_name||' '||a.last_name as actor_name from salary_history h left join employees a on a.id=h.actor_id where h.employee_id=? order by h.effective_date desc,h.id desc",eid);
        var current=query("select amount from salary_history where employee_id=? and effective_date<=? order by effective_date desc,id desc limit 1",eid,today());
        return Map.of("amount",current.isEmpty()?e.get("salary"):current.getFirst().get("amount"),"version",e.get("version"),"history",hist,"currency","TRY");
    }
    @Transactional
    public Map<String,Object> saveSalary(Long actor,Long eid,SalaryInput in) {
        notSelf(actor,eid);var row=locked(eid);version(row,in.version());require(!"TERMINATED".equals(row.get("status")),"İşten ayrılmış çalışan için yeni maaş kaydı açılamaz.");
        require(!in.effectiveDate().isBefore(today()),"Ücret değişiklikleri bugünden veya ileri bir tarihten başlatılabilir.");
        db.update("insert into salary_history(employee_id,amount,effective_date,reason,actor_id) values(?,?,?,?,?)",eid,in.amount(),in.effectiveDate(),text(in.reason()),actor);
        if(!in.effectiveDate().isAfter(today()))db.update("update employees set salary=?,version=version+1,updated_at=now() where id=?",in.amount(),eid);
        else db.update("update employees set version=version+1,updated_at=now() where id=?",eid);
        activity.audit(actor,"SALARY","SALARY_UPDATED",eid,"Geçerlilik tarihli ücret kaydı oluşturuldu.");activity.notify(eid,"Ücret bilgileriniz güncellendi","Güncel ücret ve geçmişi, yalnızca yetkili kişilerce ücret ekranından görülebilir.");return salary(eid);
    }
    public List<Map<String,Object>> accounts() {
        return query("select e.id,e.employee_number,e.first_name||' '||e.last_name as full_name,e.email,e.status,e.version,coalesce(array_agg(r.name order by r.name) filter(where r.name is not null),ARRAY[]::varchar[]) as roles from employees e left join employee_roles er on er.employee_id=e.id left join roles r on r.id=er.role_id group by e.id order by e.id desc");
    }
    @Transactional
    public void roles(Long actor,Long eid,RoleInput in) {
        notSelf(actor,eid);globalLock();version(locked(eid),in.version());
        if(!in.roles().contains(RoleName.SYSTEM_ADMIN))protectLastAdmin(eid);
        if(!in.roles().contains(RoleName.DEPARTMENT_MANAGER))require(count("select count(*) from departments where manager_id=?",eid)==0,"Önce departman yöneticisi atamasını kaldırın.");
        Set<RoleName> roles=EnumSet.of(RoleName.EMPLOYEE);roles.addAll(in.roles());
        db.update("delete from employee_roles where employee_id=?",eid);
        for(RoleName role:roles)db.update("insert into employee_roles select ?,id from roles where name=?",eid,role.name());
        db.update("update employees set version=version+1,updated_at=now() where id=?",eid);
        activity.audit(actor,"ACCOUNT","ROLES_UPDATED",eid,"Hesap rolleri güncellendi.");activity.notify(eid,"Erişim yetkileriniz güncellendi","Yeni yetkileriniz sonraki isteğinizden itibaren geçerlidir.");
    }
    @Transactional
    public void status(Long actor,Long eid,StatusInput in) {
        notSelf(actor,eid);globalLock();var row=locked(eid);version(row,in.version());
        require(!"TERMINATED".equals(row.get("status")),"İşten ayrılmış hesap yeniden etkinleştirilemez.");require(in.status()!=EmploymentStatus.TERMINATED,"İşten ayrılış HR modülünden yapılmalıdır.");
        if(in.status()!=EmploymentStatus.ACTIVE){protectLastAdmin(eid);require(count("select count(*) from departments where manager_id=?",eid)==0,"Önce departman yöneticisi atamasını kaldırın.");}
        db.update("update employees set status=?,version=version+1,auth_version=auth_version+1,updated_at=now() where id=?",in.status().name(),eid);
        activity.audit(actor,"ACCOUNT","ACCOUNT_STATUS_UPDATED",eid,"Hesap durumu güncellendi.");
    }
    private void password(String p){require(p!=null&&p.length()>=12&&p.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=72,"Parola en az 12 karakter ve en fazla 72 UTF-8 bayt olmalıdır.");}
    @Transactional
    public void resetPassword(Long actor,Long eid,String value) {
        locked(eid);password(value);db.update("update employees set password_hash=?,auth_version=auth_version+1,version=version+1,updated_at=now() where id=?",encoder.encode(value),eid);
        activity.audit(actor,"ACCOUNT","PASSWORD_RESET",eid,"Hesap parolası yenilendi; mevcut oturumlar kapatılacak.");
    }
    @Transactional
    public void changePassword(Long actor,OwnPasswordInput in) {
        locked(actor);String hash=db.queryForObject("select password_hash from employees where id=?",String.class,actor);
        require(encoder.matches(in.currentPassword(),hash),"Mevcut parola doğru değil.");resetPassword(actor,actor,in.password());
    }
    @Transactional
    public Map<String,Object> profile(Long eid,ProfileInput in) {
        db.update("update employees set phone=?,bio=?,version=version+1,updated_at=now() where id=?",text(in.phone()),text(in.bio()),eid);
        activity.audit(eid,"CAREER","PROFILE_UPDATED",eid,"Kişisel iletişim bilgileri güncellendi.");return employee(eid);
    }
    public List<Map<String,Object>> performance(Long eid,AuthenticatedEmployee actor) {
        boolean self=actor.isSelf(eid);
        return query("select p.id,p.employee_id,p.reviewer_id,e.first_name||' '||e.last_name as employee_name,r.first_name||' '||r.last_name as reviewer_name,d.name as department_name,p.period_year,p.period_type,p.quality_score,p.productivity_score,p.teamwork_score,p.communication_score,p.initiative_score,round((p.quality_score+p.productivity_score+p.teamwork_score+p.communication_score+p.initiative_score)/5.0,2) as overall_score,p.comments,p.goals,p.review_status,p.version from performance_records p join employees e on e.id=p.employee_id join employees r on r.id=p.reviewer_id join departments d on d.id=p.department_id where p.employee_id=? and (?=false or p.review_status='PUBLISHED') order by p.period_year desc,p.period_type,p.id desc",eid,self);
    }
    @Transactional
    public Map<String,Object> savePerformance(Long actor,Long eid,Long recordId,PerformanceInput in) {
        notSelf(actor,eid);var e=locked(eid);require("ACTIVE".equals(e.get("status")),"Yalnızca aktif çalışan değerlendirilebilir.");
        require(count("select count(*) from review_cycles where period_year=? and period_type=? and status='OPEN' and due_date>=?",in.periodYear(),in.periodType().name(),today())>0,"Bu dönem açık değil veya son tarihi geçti. İK önce değerlendirme dönemini açmalıdır.");
        Long rid=recordId;
        if(rid==null)rid=id("insert into performance_records(employee_id,reviewer_id,period_year,period_type,quality_score,productivity_score,teamwork_score,communication_score,initiative_score,comments,goals,review_status,department_id) values(?,?,?,?,?,?,?,?,?,?,?,?,?) returning id",eid,actor,in.periodYear(),in.periodType().name(),in.qualityScore(),in.productivityScore(),in.teamworkScore(),in.communicationScore(),in.initiativeScore(),text(in.comments()),text(in.goals()),in.reviewStatus(),e.get("departmentId"));
        else {
            var old=one("select version,review_status,period_year,period_type from performance_records where id=? and employee_id=? for update",rid,eid);version(old,in.version());
            require("DRAFT".equals(old.get("reviewStatus")),"Yayımlanmış değerlendirmeler değiştirilemez; sonraki dönemde yeni kayıt açın.");
            require(((Number)old.get("periodYear")).intValue()==in.periodYear()&&old.get("periodType").equals(in.periodType().name()),"Değerlendirme dönemi değiştirilemez.");
            db.update("update performance_records set reviewer_id=?,quality_score=?,productivity_score=?,teamwork_score=?,communication_score=?,initiative_score=?,comments=?,goals=?,review_status=?,version=version+1,updated_at=now() where id=?",actor,in.qualityScore(),in.productivityScore(),in.teamworkScore(),in.communicationScore(),in.initiativeScore(),text(in.comments()),text(in.goals()),in.reviewStatus(),rid);
        }
        activity.audit(actor,"PERFORMANCE","PERFORMANCE_SAVED",eid,"Performans değerlendirmesi "+("PUBLISHED".equals(in.reviewStatus())?"yayımlandı.":"taslak kaydedildi."));
        if("PUBLISHED".equals(in.reviewStatus()))activity.notify(eid,"Performans değerlendirmeniz yayımlandı",in.periodYear()+" / "+in.periodType()+" değerlendirmesini Performans sayfasından inceleyebilirsiniz.");return Map.of("id",rid);
    }
    public Long performanceOwner(Long id){return ((Number)one("select employee_id from performance_records where id=?",id).get("employeeId")).longValue();}
    public List<Map<String,Object>> notifications(Long eid){return query("select id,title,body,read_at,created_at from notifications where employee_id=? order by id desc limit 100",eid);}
    @Transactional public void readNotification(Long eid,Long nid){if(db.update("update notifications set read_at=coalesce(read_at,now()) where id=? and employee_id=?",nid,eid)==0)throw new ManagementException(404,"Bildirim bulunamadı.");}
    public List<Map<String,Object>> audit(AuthenticatedEmployee me) {
        if(me.has(Permission.ACCOUNT_READ_ALL))return query("select a.id,a.category,a.action,a.subject_id,a.description,a.created_at,e.first_name||' '||e.last_name as actor_name from audit_events a left join employees e on e.id=a.actor_id where a.category='ACCOUNT' order by a.id desc limit 200");
        if(me.has(Permission.EMPLOYEE_READ_ALL))return query("select a.id,a.category,a.action,a.subject_id,a.description,a.created_at,e.first_name||' '||e.last_name as actor_name from audit_events a left join employees e on e.id=a.actor_id where a.category<>'ACCOUNT' order by a.id desc limit 200");
        return query("select a.id,a.category,a.action,a.subject_id,a.description,a.created_at,e.first_name||' '||e.last_name as actor_name from audit_events a left join employees e on e.id=a.actor_id where a.actor_id=? or a.subject_id=? order by a.id desc limit 100",me.getEmployeeId(),me.getEmployeeId());
    }
    public List<Map<String,Object>> holidays(){return query("select day,name from company_holidays order by day");}
    @Transactional public void holiday(Long actor,HolidayInput in) {
        db.execute("select pg_advisory_xact_lock(31714002)");
        require(!in.day().isBefore(today()),"Geçmiş tarihe tatil eklenemez.");
        require(count("select count(*) from leave_requests where start_date<=? and end_date>=? and status in ('DRAFT','PENDING_MANAGER_APPROVAL','PENDING_HR_APPROVAL','APPROVED')",in.day(),in.day())==0,"Bu tarihi kapsayan izinler var. Gün sayıları değişmesin diye tatil eklenemiyor; önce talepleri sonuçlandırın/yeniden oluşturun.");
        db.update("insert into company_holidays(day,name,actor_id) values(?,?,?)",in.day(),text(in.name()),actor);activity.audit(actor,"LEAVE","HOLIDAY_CREATED",null,"Şirket tatil takvimine gün eklendi.");
    }
    public List<Map<String,Object>> grants(Long eid){return query("select grant_year,days,reason,created_at from leave_grants where employee_id=? order by grant_year desc",eid);}
    @Transactional public void grant(Long actor,Long eid,GrantInput in) {
        databaseContext.set(actor, "ANNUAL_GRANT");
        notSelf(actor,eid);var row=locked(eid);version(row,in.version());require("ACTIVE".equals(row.get("status")),"Yalnızca aktif çalışana hak tanımlanabilir.");
        require(in.year()==today().getYear(),"Hak tanımı yalnızca içinde bulunulan yıl için yapılabilir.");
        db.update("insert into leave_grants(employee_id,grant_year,days,reason,actor_id) values(?,?,?,?,?)",eid,in.year(),in.days(),text(in.reason()),actor);
        db.update("update employees set annual_leave_balance=annual_leave_balance+?,version=version+1,updated_at=now() where id=?",in.days(),eid);
        activity.audit(actor,"LEAVE","LEAVE_GRANTED",eid,"Yıllık izin hakkı tanımlandı.");activity.notify(eid,"İzin hakkınız güncellendi",in.year()+" yılı için "+in.days()+" gün izin hakkı eklendi.");
    }
    public Map<String,Object> calendar(AuthenticatedEmployee me,int year,int month) {
        require(year>=2000&&year<=2100&&month>=1&&month<=12,"Geçerli bir yıl ve ay seçin.");LocalDate from=LocalDate.of(year,month,1),to=from.plusMonths(1).minusDays(1);
        String condition;Object scope;
        if(me.has(Permission.LEAVE_READ_ALL)){condition="1=?";scope=1;}
        else if(me.has(Permission.LEAVE_READ_DEPARTMENT)&&me.getManagedDepartmentId()!=null){condition="e.department_id=?";scope=me.getManagedDepartmentId();}
        else {condition="e.id=?";scope=me.getEmployeeId();}
        // Calendar omits private leave reasons, comments and salary data.
        var leaves=query("select l.id,e.id as employee_id,e.first_name||' '||e.last_name as employee_name,d.name as department_name,l.start_date,l.end_date,l.leave_type,l.status from leave_requests l join employees e on e.id=l.employee_id join departments d on d.id=e.department_id where "+condition+" and l.status in ('PENDING_MANAGER_APPROVAL','PENDING_HR_APPROVAL','APPROVED') and l.start_date<=? and l.end_date>=? order by l.start_date,e.first_name",scope,to,from);
        return Map.of("leaves",leaves,"holidays",query("select day,name from company_holidays where day between ? and ? order by day",from,to),"year",year,"month",month);
    }
    public Map<String,Object> home(AuthenticatedEmployee me) {
        Long eid=me.getEmployeeId();var data=new LinkedHashMap<String,Object>();data.put("profile",employee(eid));data.put("unreadNotifications",count("select count(*) from notifications where employee_id=? and read_at is null",eid));
        data.put("leaveBalance",db.queryForObject("select annual_leave_balance from employees where id=?",Integer.class,eid));
        data.put("ownPending",count("select count(*) from leave_requests where employee_id=? and status in ('PENDING_MANAGER_APPROVAL','PENDING_HR_APPROVAL')",eid));
        data.put("publishedReviews",count("select count(*) from performance_records where employee_id=? and review_status='PUBLISHED'",eid));
        if(me.has(Permission.EMPLOYEE_READ_ALL)) {
            data.put("activeEmployees",count("select count(*) from employees where status='ACTIVE'"));
            data.put("pendingApprovals",count("select count(*) from leave_requests where status='PENDING_HR_APPROVAL' and employee_id<>?",eid));
            data.put("anniversaries",query("select id,first_name||' '||last_name as full_name,hire_date from employees where status='ACTIVE' and extract(month from hire_date)=? order by extract(day from hire_date)",today().getMonthValue()));
        }else if(me.getManagedDepartmentId()!=null&&me.has(Permission.LEAVE_READ_DEPARTMENT)) {
            data.put("activeEmployees",count("select count(*) from employees where department_id=? and status='ACTIVE'",me.getManagedDepartmentId()));
            data.put("pendingApprovals",count("select count(*) from leave_requests l join employees e on e.id=l.employee_id where e.department_id=? and l.status='PENDING_MANAGER_APPROVAL' and e.id<>?",me.getManagedDepartmentId(),eid));
        }
        if(me.has(Permission.ACCOUNT_READ_ALL))data.put("activeAccounts",count("select count(*) from employees where status='ACTIVE'"));
        return data;
    }
    public List<Map<String,Object>> cycles(){return query("select id,period_year,period_type,due_date,status from review_cycles order by period_year desc,period_type");}
    @Transactional public void cycle(Long actor,CycleInput in){
        require(!in.dueDate().isBefore(today()),"Son tarih geçmişte olamaz.");
        db.update("insert into review_cycles(period_year,period_type,due_date,actor_id) values(?,?,?,?)",in.year(),in.period().name(),in.dueDate(),actor);
        activity.audit(actor,"PERFORMANCE","CYCLE_OPENED",null,"Değerlendirme dönemi açıldı: "+in.year()+" / "+in.period());
    }
    @Transactional public void closeCycle(Long actor,Long id){
        var row=one("select period_year,period_type,status from review_cycles where id=? for update",id);
        require(count("select count(*) from performance_records where period_year=? and period_type=? and review_status='DRAFT'",row.get("periodYear"),row.get("periodType"))==0,"Bu dönemde taslak değerlendirmeler var. Önce yayımlayın.");
        db.update("update review_cycles set status='CLOSED' where id=?",id);
        activity.audit(actor,"PERFORMANCE","CYCLE_CLOSED",null,"Değerlendirme dönemi kapatıldı.");
    }
    public Map<String,Object> leaveContext(AuthenticatedEmployee me,Long id){
        var request=one("select l.employee_id,e.department_id,l.start_date,l.end_date from leave_requests l join employees e on e.id=l.employee_id where l.id=?",id);
        Long department=((Number)request.get("departmentId")).longValue();
        if(!me.has(Permission.LEAVE_READ_ALL)&&!(me.has(Permission.LEAVE_READ_DEPARTMENT)&&me.managesDepartment(department)))throw new ManagementException(403,"Ekip uygunluğuna erişiminiz yok.");
        return Map.of("overlappingColleagues",count("select count(distinct l.employee_id) from leave_requests l join employees e on e.id=l.employee_id where e.department_id=? and l.employee_id<>? and l.start_date<=?::date and l.end_date>=?::date and l.status in ('PENDING_MANAGER_APPROVAL','PENDING_HR_APPROVAL','APPROVED')",department,request.get("employeeId"),request.get("endDate"),request.get("startDate")),"departmentName",one("select name from departments where id=?",department).get("name"));
    }

}
