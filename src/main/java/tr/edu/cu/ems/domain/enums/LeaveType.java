package tr.edu.cu.ems.domain.enums;

/** İzin türleri. Değerler DB'deki ck_leave_requests_type ile aynıdır. */
public enum LeaveType {
    ANNUAL,   // yıllık izin (bakiyeden düşer)
    SICK,     // hastalık izni
    UNPAID,   // ücretsiz izin
    EXCUSE    // mazeret izni
}
