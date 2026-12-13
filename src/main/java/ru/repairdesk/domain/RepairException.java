package ru.repairdesk.domain;

public class RepairException extends RuntimeException {
    public enum Code {
        INVALID_REQUEST, TICKET_NOT_FOUND, TECHNICIAN_NOT_FOUND, INVALID_TRANSITION
    }

    private final Code code;

    public RepairException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code getCode() {
        return code;
    }
}
