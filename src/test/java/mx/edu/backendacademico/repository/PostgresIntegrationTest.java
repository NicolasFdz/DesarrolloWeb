package mx.edu.backendacademico.repository;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import mx.edu.backendacademico.domain.*;
import mx.edu.backendacademico.exception.OperacionAcademicaException;
import mx.edu.backendacademico.repository.jpa.*;
import mx.edu.backendacademico.service.InscripcionService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class PostgresIntegrationTest {
    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        // Un puerto efímero impide depender de una base compartida de tu equipo.
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired AlumnoSpringDataRepository alumnos;
    @Autowired MateriaRepository materias;
    @Autowired InscripcionRepository inscripciones;
    @Autowired InscripcionService servicio;
    @Autowired IdempotencyRequestRepository solicitudes;
    @Autowired MockMvc mvc;

    @Test void noSobrepasaElCupoNiRepiteUnaInscripcion() {
        var a = alumnos.saveAndFlush(new AlumnoEntity(new Alumno(null, "P1", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO)));
        var b = alumnos.saveAndFlush(new AlumnoEntity(new Alumno(null, "P2", "Emmy", "emmy@u.mx", EstatusAlumno.ACTIVO)));
        var materia = materias.saveAndFlush(new MateriaEntity("P101", "Pruebas", 4, 1));
        servicio.inscribir(a.getId(), materia.getId());
        var repetida = assertThrows(OperacionAcademicaException.class, () -> servicio.inscribir(a.getId(), materia.getId()));
        assertEquals("INSCRIPCION_DUPLICADA", repetida.getCodigo());
        var llena = assertThrows(OperacionAcademicaException.class, () -> servicio.inscribir(b.getId(), materia.getId()));
        assertEquals("SIN_CUPO", llena.getCodigo());
        // Las llamadas anteriores pasaron por el proxy real y terminaron su transacción.
        assertEquals(1, inscripciones.countByMateriaId(materia.getId()));
    }

    @Test void dosSolicitudesConcurrentesConLaMismaClaveReutilizanLaRespuesta() throws Exception {
        String key = "same-key-" + java.util.UUID.randomUUID();
        String unique = java.util.UUID.randomUUID().toString().replace("-", "");
        String payload = """
                {"matricula":"IDEM-%s","nombre":"Ada Lovelace","correo":"ada-%s@u.mx"}
                """.formatted(unique.substring(0, 20), unique);

        var results = concurrently(key, payload, payload);

        assertEquals(201, results.get(0).getResponse().getStatus());
        assertEquals(201, results.get(1).getResponse().getStatus());
        assertEquals(results.get(0).getResponse().getHeader("Location"),
                results.get(1).getResponse().getHeader("Location"));
        assertEquals(results.get(0).getResponse().getContentAsString(),
                results.get(1).getResponse().getContentAsString());
        assertTrue(solicitudes.existsById(key));
    }

    @Test void mismaClaveConContenidoDistintoSeRechazaAunqueLasSolicitudesSeanConcurrentes() throws Exception {
        String key = "different-payload-" + java.util.UUID.randomUUID();
        String unique = java.util.UUID.randomUUID().toString().replace("-", "");
        String first = """
                {"matricula":"IDEM-A-%s","nombre":"Ada Lovelace","correo":"ada-%s@u.mx"}
                """.formatted(unique.substring(0, 20), unique);
        String second = """
                {"matricula":"IDEM-B-%s","nombre":"Emmy Noether","correo":"emmy-%s@u.mx"}
                """.formatted(unique.substring(0, 20), unique);

        var results = concurrently(key, first, second);

        assertEquals(1, results.stream().filter(result -> result.getResponse().getStatus() == 201).count());
        assertEquals(1, results.stream().filter(result -> result.getResponse().getStatus() == 409).count());
        assertTrue(solicitudes.existsById(key));
    }

    private java.util.List<MvcResult> concurrently(String key, String first, String second) throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<MvcResult> one = executor.submit(() -> sendWhenReleased(ready, start, key, first));
            Future<MvcResult> two = executor.submit(() -> sendWhenReleased(ready, start, key, second));
            assertTrue(ready.await(10, java.util.concurrent.TimeUnit.SECONDS));
            start.countDown();
            return java.util.List.of(
                    one.get(20, java.util.concurrent.TimeUnit.SECONDS),
                    two.get(20, java.util.concurrent.TimeUnit.SECONDS));
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private MvcResult sendWhenReleased(CountDownLatch ready, CountDownLatch start, String key, String payload)
            throws Exception {
        ready.countDown();
        if (!start.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
            throw new IllegalStateException("No se liberó la barrera de solicitudes concurrentes");
        }
        return mvc.perform(post("/api/v1/alumnos")
                .with(httpBasic("docente", "docente123"))
                .with(csrf())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
                .andReturn();
    }
}