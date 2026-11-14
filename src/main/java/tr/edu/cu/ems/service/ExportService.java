package tr.edu.cu.ems.service;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.zip.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tr.edu.cu.ems.security.*;

@Service
public class ExportService {
    private final ManagementService service;private final JdbcTemplate db;private final ActivityService activity;private final Clock clock;
    public ExportService(ManagementService service,JdbcTemplate db,ActivityService activity,Clock clock){this.service=service;this.db=db;this.activity=activity;this.clock=clock;}
    private Long department(AuthenticatedEmployee me){
        if(me.has(Permission.REPORT_COMPANY))return 0L;
        if(me.has(Permission.REPORT_DEPARTMENT)&&me.getManagedDepartmentId()!=null)return me.getManagedDepartmentId();
        throw new ManagementException(403,"Rapor yetkiniz yok.");
    }
    private void year(int y){if(y<2000||y>2100)throw new ManagementException(422,"Yıl 2000 ile 2100 arasında olmalıdır.");}
    @Transactional
    public byte[] export(AuthenticatedEmployee me,String type,String format,int year) {
        year(year);Long dep=department(me);List<Map<String,Object>> rows;
        switch(type){
            case "employees" -> rows=service.query("select e.employee_number as sicil,e.first_name||' '||e.last_name as ad_soyad,d.name as departman,e.job_title as unvan,e.hire_date as ise_giris,e.status as durum from employees e join departments d on d.id=e.department_id where (?=0 or d.id=?) order by e.id",dep,dep);
            case "leaves" -> rows=service.query("select e.employee_number as sicil,e.first_name||' '||e.last_name as ad_soyad,d.name as departman,l.leave_type as izin_turu,l.start_date as baslangic,l.end_date as bitis,l.total_days as is_gunu,l.status as durum from leave_requests l join employees e on e.id=l.employee_id join departments d on d.id=l.department_id where (?=0 or d.id=?) and extract(year from l.start_date)<=? and extract(year from l.end_date)>=? order by l.start_date",dep,dep,year,year);
            case "performance" -> rows=service.query("select e.employee_number as sicil,e.first_name||' '||e.last_name as ad_soyad,d.name as departman,p.period_year as yil,p.period_type as donem,round((quality_score+productivity_score+teamwork_score+communication_score+initiative_score)/5.0,2) as puan,p.comments as geri_bildirim,p.goals as hedefler from performance_records p join employees e on e.id=p.employee_id join departments d on d.id=p.department_id where (?=0 or d.id=?) and p.period_year=? and p.review_status='PUBLISHED' order by d.name,e.id",dep,dep,year);
            case "salaries" -> {
                if(!me.has(Permission.SALARY_READ_ALL))throw new ManagementException(403,"Ücret raporu yalnızca İK'ya açıktır.");
                rows=service.query("select e.employee_number as sicil,e.first_name||' '||e.last_name as ad_soyad,d.name as departman,coalesce((select amount from salary_history h where h.employee_id=e.id and h.effective_date<=? order by effective_date desc,id desc limit 1),e.salary) as brut_aylik_tl from employees e join departments d on d.id=e.department_id where e.status='ACTIVE' order by d.name,e.id",LocalDate.now(clock));
            }
            default -> throw new ManagementException(422,"Bilinmeyen rapor türü.");
        }
        if(!Set.of("csv","xlsx").contains(format))throw new ManagementException(422,"CSV veya XLSX seçin.");
        List<String> columns=rows.isEmpty()?List.of("sonuc"):new ArrayList<>(rows.getFirst().keySet());
        activity.audit(me.getEmployeeId(),"REPORT","REPORT_EXPORTED",null,"Rapor dışa aktarıldı: "+type+" / "+format+" / "+rows.size()+" satır.");
        return format.equals("csv")?csv(columns,rows):xlsx(columns,rows);
    }
    public Map<String,Object> summary(AuthenticatedEmployee me,int year,String period) {
        year(year);if(!Set.of("Q1","Q2","Q3","Q4","ANNUAL").contains(period))throw new ManagementException(422,"Geçersiz dönem.");Long dep=department(me);
        var current=service.query("select count(*) as kayit_sayisi,round(avg((quality_score+productivity_score+teamwork_score+communication_score+initiative_score)/5.0),2) as ortalama from performance_records where review_status='PUBLISHED' and period_year=? and period_type=? and (?=0 or department_id=?)",year,period,dep,dep).getFirst();
        var previous=service.query("select count(*) as kayit_sayisi,round(avg((quality_score+productivity_score+teamwork_score+communication_score+initiative_score)/5.0),2) as ortalama from performance_records where review_status='PUBLISHED' and period_year=? and period_type=? and (?=0 or department_id=?)",year-1,period,dep,dep).getFirst();
        return Map.of("year",year,"previousYear",year-1,"period",period,"current",current,"previous",previous,
            "headcount",db.queryForObject("select count(*) from employees where status='ACTIVE' and (?=0 or department_id=?)",Integer.class,dep,dep));
    }
    private static byte[] csv(List<String> columns,List<Map<String,Object>> rows){
        StringBuilder out=new StringBuilder("\uFEFF");out.append(columns.stream().map(ExportService::cell).collect(java.util.stream.Collectors.joining(","))).append("\r\n");
        for(var row:rows){out.append(columns.stream().map(c->cell(Objects.toString(row.get(c),""))).collect(java.util.stream.Collectors.joining(","))).append("\r\n");}
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }
    private static String cell(String value){String stripped=value.stripLeading();if(!stripped.isEmpty()&&"=+-@\t\r\n".indexOf(stripped.charAt(0))>=0)value="'"+value;return "\""+value.replace("\"","\"\"")+"\"";}
    private static String xml(String value){return value.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]","").replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}
    private static String col(int i){String s="";for(i++;i>0;i=(i-1)/26)s=(char)('A'+(i-1)%26)+s;return s;}
    private static byte[] xlsx(List<String> columns,List<Map<String,Object>> rows){
        try(var bytes=new ByteArrayOutputStream();var zip=new ZipOutputStream(bytes,StandardCharsets.UTF_8)){
            put(zip,"[Content_Types].xml","<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/></Types>");
            put(zip,"_rels/.rels","<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            put(zip,"xl/workbook.xml","<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"EMS Rapor\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            put(zip,"xl/_rels/workbook.xml.rels","<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>");
            put(zip,"xl/styles.xml","<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><color rgb=\"FFFFFFFF\"/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF172C48\"/><bgColor indexed=\"64\"/></patternFill></fill></fills><borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFill=\"1\" applyFont=\"1\"/></cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>");
            StringBuilder sheet=new StringBuilder("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><cols>");
            for(int i=0;i<columns.size();i++)sheet.append("<col min=\"").append(i+1).append("\" max=\"").append(i+1).append("\" width=\"24\" customWidth=\"1\"/>");sheet.append("</cols><sheetData>");
            List<Map<String,Object>> all=new ArrayList<>();Map<String,Object> header=new LinkedHashMap<>();columns.forEach(c->header.put(c,c));all.add(header);all.addAll(rows);
            for(int i=0;i<all.size();i++){sheet.append("<row r=\"").append(i+1).append("\">");for(int j=0;j<columns.size();j++){Object v=all.get(i).get(columns.get(j));String ref=col(j)+(i+1);if(v instanceof Number)sheet.append("<c r=\"").append(ref).append("\"><v>").append(v).append("</v></c>");else sheet.append("<c r=\"").append(ref).append("\" t=\"inlineStr\" s=\"").append(i==0?1:0).append("\"><is><t xml:space=\"preserve\">").append(xml(Objects.toString(v,""))).append("</t></is></c>");}sheet.append("</row>");}
            sheet.append("</sheetData><autoFilter ref=\"A1:").append(col(columns.size()-1)).append(all.size()).append("\"/></worksheet>");put(zip,"xl/worksheets/sheet1.xml",sheet.toString());zip.finish();return bytes.toByteArray();
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    private static void put(ZipOutputStream zip,String path,String body)throws IOException{zip.putNextEntry(new ZipEntry(path));zip.write(body.getBytes(StandardCharsets.UTF_8));zip.closeEntry();}
}
