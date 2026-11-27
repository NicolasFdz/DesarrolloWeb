package mx.edu.backendacademico.exception;

public class IdempotencyKeyReuseException extends RuntimeException {
    public IdempotencyKeyReuseException() {
        super("La clave de idempotencia ya se utilizó con otros datos");
    }
}
