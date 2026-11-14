package tr.edu.cu.ems.domain.exception;

/** Rapor parametresi geçersiz (ör. yıl aralığı dışında). HTTP 400. */
public class InvalidReportParameterException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvalidReportParameterException(String message) {
        super(message);
    }
}
