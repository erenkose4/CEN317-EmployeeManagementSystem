package tr.edu.cu.ems.service.dto.report;

import java.util.List;

/**
 * "Aylık izin kullanım yoğunluğu": departman x ay ısı haritası verisi. Yalnızca ONAYLANMIŞ izinlerin
 * hafta içi günleri, ait oldukları aya göre sayılır (ayı aşan izinler aylara bölünür).
 *
 * <p>{@code cells} seyrek DEĞİLDİR: her (departman, ay) çifti için bir hücre vardır (izin yoksa 0), böylece
 * grafik boş kare bırakmaz. {@code departmentIndex}, {@code departments} listesindeki 0 tabanlı sıradır;
 * {@code month} 1-12'dir. {@code maxLeaveDays}, renk ölçeğinin üst sınırı içindir.
 */
public record LeaveIntensityReport(int year, List<DepartmentRef> departments, List<Integer> months,
                                   List<Cell> cells, long maxLeaveDays) {

    public record Cell(int departmentIndex, int month, long leaveDays) {
    }
}
