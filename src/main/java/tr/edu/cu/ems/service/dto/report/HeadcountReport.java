package tr.edu.cu.ems.service.dto.report;

import java.util.List;

/** "Departmanlara göre çalışan sayısı": işten ayrılanlar (TERMINATED) sayılmaz, çalışanı olmayan departmanlar 0 ile yer alır. */
public record HeadcountReport(long total, List<Item> departments) {

    public record Item(Long departmentId, String departmentName, long employeeCount) {
    }
}
