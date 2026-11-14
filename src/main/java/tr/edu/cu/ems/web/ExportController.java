package tr.edu.cu.ems.web;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tr.edu.cu.ems.security.*;
import tr.edu.cu.ems.service.ExportService;
@RestController @RequestMapping("/api/workspace")
public class ExportController {
    private final ExportService service;
    public ExportController(ExportService service){this.service=service;}
    @PreAuthorize(Policies.REPORT_ACCESS) @GetMapping("/summary")
    public Map<String,Object> summary(@AuthenticationPrincipal AuthenticatedEmployee me,@RequestParam int year,@RequestParam(defaultValue="ANNUAL") String period){return service.summary(me,year,period);}
    @PreAuthorize(Policies.REPORT_ACCESS) @GetMapping("/export")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal AuthenticatedEmployee me,@RequestParam String type,@RequestParam(defaultValue="csv") String format,@RequestParam int year){
        byte[] body=service.export(me,type,format,year);
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=\"ems-"+type+"-"+year+"."+format+"\"")
            .header("Cache-Control","no-store").contentType(MediaType.parseMediaType(format.equals("xlsx")?"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet":"text/csv;charset=UTF-8")).body(body);
    }
}
