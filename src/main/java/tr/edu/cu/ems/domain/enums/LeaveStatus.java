package tr.edu.cu.ems.domain.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * İzin talebinin iş akışı durumları. Sabit adları DB'deki ck_leave_requests_status ile aynıdır
 * (değiştirmek yeni bir migrasyon gerektirir). Türkçe karşılıklar:
 *
 * <pre>
 *   DRAFT                    = TASLAK
 *   PENDING_MANAGER_APPROVAL = YÖNETİCİ_ONAYI_BEKLİYOR
 *   PENDING_HR_APPROVAL      = HR_ONAYI_BEKLİYOR
 *   APPROVED                 = ONAYLANDI
 *   REJECTED                 = REDDEDİLDİ
 *   CANCELLED                = İPTAL
 * </pre>
 *
 * <p>Geçiş kuralları (durum makinesi): {@code LeaveStateMachine}. Burada yalnızca durumların
 * kendi özellikleri bulunur.
 */
public enum LeaveStatus {
    DRAFT("Taslak"),
    PENDING_MANAGER_APPROVAL("Yönetici onayı bekliyor"),
    PENDING_HR_APPROVAL("İK onayı bekliyor"),
    APPROVED("Onaylandı"),
    REJECTED("Reddedildi"),
    CANCELLED("İptal edildi");

    /**
     * Takvimi "işgal eden" durumlar: aynı çalışan için bu durumdaki talepler çakışamaz.
     * DİKKAT: V1__init_schema.sql içindeki ex_leave_requests_no_overlap kısıtının
     * WHERE koşuluyla aynı tutulmalıdır.
     */
    private static final Set<LeaveStatus> CALENDAR_OCCUPYING =
            EnumSet.of(PENDING_MANAGER_APPROVAL, PENDING_HR_APPROVAL, APPROVED);

    private final String label;

    LeaveStatus(String label) {
        this.label = label;
    }

    /** Arayüzde gösterilecek Türkçe ad. */
    public String getLabel() {
        return label;
    }

    public boolean occupiesCalendar() {
        return CALENDAR_OCCUPYING.contains(this);
    }

    /**
     * Yıllık izin günleri bu durumlarda bakiyeden DÜŞÜLMÜŞ (rezerve) kabul edilir: gönderimde
     * düşülür, ret/iptalde iade edilir. Takvimi işgal etme ile aynı kümedir; böylece bekleyen
     * talepler bakiyeyi çifte harcayamaz.
     */
    public boolean reservesLeaveBalance() {
        return occupiesCalendar();
    }

    public boolean isPending() {
        return this == PENDING_MANAGER_APPROVAL || this == PENDING_HR_APPROVAL;
    }

    /** Bu durumdan hiçbir yere geçiş yoktur. */
    public boolean isTerminal() {
        return this == REJECTED || this == CANCELLED;
    }
}
