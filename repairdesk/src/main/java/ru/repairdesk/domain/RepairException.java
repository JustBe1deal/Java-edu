package ru.repairdesk.domain;

public class RepairException extends RuntimeException {
    private final ErrorCode code;

    public RepairException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
