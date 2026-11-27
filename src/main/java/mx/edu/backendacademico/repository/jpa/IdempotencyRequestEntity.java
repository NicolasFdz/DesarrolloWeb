package mx.edu.backendacademico.repository.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import mx.edu.backendacademico.domain.EstatusAlumno;
import mx.edu.backendacademico.dto.AlumnoResponse;

@Entity
@Table(name = "idempotency_requests")
public class IdempotencyRequestEntity {
    @Id
    @Column(name = "idempotency_key", length = 128)
    private String key;

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    private String fingerprint;

    @Column(name = "response_status")
    private Integer responseStatus;

    @Column(name = "response_location", length = 512)
    private String responseLocation;

    @Column(name = "response_alumno_id")
    private Long responseAlumnoId;

    @Column(name = "response_matricula", length = 30)
    private String responseMatricula;

    @Column(name = "response_nombre", length = 120)
    private String responseNombre;

    @Column(name = "response_correo", length = 160)
    private String responseCorreo;

    @Enumerated(EnumType.STRING)
    @Column(name = "response_estatus", length = 20)
    private EstatusAlumno responseEstatus;

    protected IdempotencyRequestEntity() { }

    public IdempotencyRequestEntity(String key, String fingerprint) {
        this.key = key;
        this.fingerprint = fingerprint;
    }

    public String getFingerprint() {
        return fingerprint;
    }

    public Integer getResponseStatus() {
        return responseStatus;
    }

    public String getResponseLocation() {
        return responseLocation;
    }

    public AlumnoResponse getResponseBody() {
        if (responseAlumnoId == null || responseMatricula == null || responseNombre == null
                || responseCorreo == null || responseEstatus == null) {
            return null;
        }
        return new AlumnoResponse(responseAlumnoId, responseMatricula, responseNombre,
                responseCorreo, responseEstatus);
    }

    public void complete(int status, String location, AlumnoResponse body) {
        this.responseStatus = status;
        this.responseLocation = location;
        this.responseAlumnoId = body.id();
        this.responseMatricula = body.matricula();
        this.responseNombre = body.nombre();
        this.responseCorreo = body.correo();
        this.responseEstatus = body.estatus();
    }
}
