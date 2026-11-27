package mx.edu.backendacademico.exception;

public class IdempotencyKeyInvalidException extends RuntimeException {
    public IdempotencyKeyInvalidException() {
        super("La clave de idempotencia debe contener entre 1 y 128 caracteres imprimibles");
    }
}
