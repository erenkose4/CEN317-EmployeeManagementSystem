package tr.edu.cu.ems.domain.exception;

/** Departman bulunamadı. HTTP 404. */
public class DepartmentNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public DepartmentNotFoundException(Long departmentId) {
        super("Departman bulunamadı: " + departmentId);
    }
}
