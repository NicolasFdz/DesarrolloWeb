package mx.edu.backendacademico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import mx.edu.backendacademico.service.AlumnoService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:contexto;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class BackendAcademicoApplicationTests {
    @Autowired MockMvc mvc;
    @Autowired AlumnoService alumnos;
    @Autowired CacheManager cacheManager;

    // Comprueba ensamblado y mapeo JPA. PostgreSQL y migraciones se prueban en U09.
    @Test void cargaElContextoConBaseEfimera() { }

    @Test
    void healthIsPublicAndMetricsRequireAdmin() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/metrics").with(httpBasic("docente", "docente123")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/actuator/metrics").with(httpBasic("admin", "admin123")))
                .andExpect(status().isOk());
    }

    @Test
    void actualizarAlumnoInvalidaLaEntradaCacheada() {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        var creado = alumnos.crear("U12" + unique, "Ada Lovelace", unique + "@u.mx");
        assertEquals("Ada Lovelace", alumnos.buscar(creado.id()).nombre());
        assertNotNull(cacheManager.getCache("alumnos").get(creado.id()));

        alumnos.actualizar(creado.id(), "Ada Byron", unique + "@u.mx");

        assertNull(cacheManager.getCache("alumnos").get(creado.id()));
        assertEquals("Ada Byron", alumnos.buscar(creado.id()).nombre());
    }
}