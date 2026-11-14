package tr.edu.cu.ems.service;

public class ManagementException extends RuntimeException {
    private final int status;
    public ManagementException(int status, String message) { super(message); this.status = status; }
    public int getStatus() { return status; }
}
