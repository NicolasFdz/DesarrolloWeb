package mx.edu.backendacademico.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import mx.edu.backendacademico.dto.AlumnoMapper;
import mx.edu.backendacademico.dto.AlumnoResponse;
import mx.edu.backendacademico.dto.CrearAlumnoRequest;
import mx.edu.backendacademico.exception.IdempotencyKeyInvalidException;
import mx.edu.backendacademico.exception.IdempotencyKeyReuseException;
import mx.edu.backendacademico.repository.jpa.IdempotencyRequestEntity;
import mx.edu.backendacademico.repository.jpa.IdempotencyRequestRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CrearAlumnoIdempotenteService {
    private static final String LOCATION_PREFIX = "/api/v1/alumnos/";

    private final TransactionTemplate transaction;
    private final IdempotencyRequestRepository requests;
    private final AlumnoService alumnos;
    public CrearAlumnoIdempotenteService(
            PlatformTransactionManager transactionManager,
            IdempotencyRequestRepository requests,
            AlumnoService alumnos) {
        this.transaction = new TransactionTemplate(transactionManager);
        this.requests = requests;
        this.alumnos = alumnos;
    }

    public Resultado crear(String key, CrearAlumnoRequest request) {
        validateKey(key);
        String fingerprint = fingerprint(request);

        try {
            return transaction.execute(status -> {
                var stored = requests.saveAndFlush(new IdempotencyRequestEntity(key, fingerprint));
                var alumno = alumnos.crear(request.matricula(), request.nombre(), request.correo());
                String location = LOCATION_PREFIX + alumno.id();
                var body = AlumnoMapper.toResponse(alumno);
                stored.complete(201, location, body);
                requests.saveAndFlush(stored);
                return new Resultado(201, location, body);
            });
        } catch (DataIntegrityViolationException ex) {
            var stored = requests.findById(key).orElseThrow(() -> ex);
            if (!stored.getFingerprint().equals(fingerprint)) {
                throw new IdempotencyKeyReuseException();
            }
            if (stored.getResponseStatus() == null || stored.getResponseLocation() == null
                    || stored.getResponseBody() == null) {
                throw new IllegalStateException("La solicitud idempotente no tiene una respuesta confirmada", ex);
            }
            return new Resultado(stored.getResponseStatus(), stored.getResponseLocation(), stored.getResponseBody());
        }
    }

    private static void validateKey(String key) {
        if (key == null || key.isBlank() || key.length() > 128 || !key.equals(key.strip())
                || key.chars().anyMatch(Character::isISOControl)) {
            throw new IdempotencyKeyInvalidException();
        }
    }

    private static String fingerprint(CrearAlumnoRequest request) {
        var fields = new String[] {
                request.matricula().strip().toUpperCase(Locale.ROOT),
                request.nombre().strip(),
                request.correo().strip()
        };
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String field : fields) {
                byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
                digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no está disponible", ex);
        }
    }

    public record Resultado(int status, String location, AlumnoResponse body) { }
}
