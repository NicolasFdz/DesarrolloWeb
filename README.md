# Backend académico — Unidad 12 y reto

Guía de ejecución y verificación repetible en Windows PowerShell, sin depender de un IDE.

## Requisitos

- Git.
- JDK 25 para la ruta de construcción indicada por la unidad. El contenedor también usa Java 25.
- JDK 21 si se desea compilar o ejecutar localmente con la versión objetivo mínima del proyecto.
- Docker Desktop con contenedores Linux para PostgreSQL, Compose y la prueba de integración con Testcontainers.

El proyecto fija `maven.compiler.release=21`: JDK 25 compila el código para Java 21, sin APIs ni funciones preview de Java 25. El JAR puede ejecutarse con Java 21 o superior; Compose lo ejecuta en una imagen JRE 25.

Para obtener una copia limpia de la rama del reto:

```powershell
git clone --branch reto-u12 --single-branch https://github.com/NicolasFdz/DesarrolloWeb.git
Set-Location .\DesarrolloWeb
```

Instala ambos JDK desde Eclipse Temurin, por ejemplo:

```powershell
winget install EclipseAdoptium.Temurin.25.JDK
winget install EclipseAdoptium.Temurin.21.JDK
```

Abre una terminal nueva y verifica que el JDK 25 sea el activo:

```powershell
java -version
.\mvnw.cmd -version
```

Si hay varias versiones, configura `JAVA_HOME` con la ruta instalada antes de ejecutar Maven:

```powershell
$jdk25 = Get-ChildItem "$env:ProgramFiles\Eclipse Adoptium" -Directory |
    Where-Object Name -Like 'jdk-25*' |
    Sort-Object Name -Descending |
    Select-Object -First 1
if (-not $jdk25) { throw 'No se encontró JDK 25 de Eclipse Temurin.' }
$env:JAVA_HOME = $jdk25.FullName
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
.\mvnw.cmd -version
```

Para comprobar la compilación con JDK 21, cambia `JAVA_HOME` a su instalación y repite las pruebas. Ambas versiones producen bytecode Java 21:

```powershell
$jdk21 = Get-ChildItem "$env:ProgramFiles\Eclipse Adoptium" -Directory |
    Where-Object Name -Like 'jdk-21*' |
    Sort-Object Name -Descending |
    Select-Object -First 1
if (-not $jdk21) { throw 'No se encontró JDK 21 de Eclipse Temurin.' }
$env:JAVA_HOME = $jdk21.FullName
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw.cmd clean test package
```

## Construcción, pruebas e inicio

Desde la raíz del proyecto:

```powershell
.\mvnw.cmd clean test package
docker compose up --build -d
docker compose ps
docker compose logs -f app
```

Maven ejecuta la suite, incluidas las pruebas de PostgreSQL con Testcontainers. La imagen necesita el JAR que genera `package`. Compose espera a que PostgreSQL pase su healthcheck antes de iniciar la aplicación; PostgreSQL sólo queda expuesto dentro de la red de Compose y la API se publica en `localhost:8080`.

En otra terminal, comprueba los endpoints de operación:

```powershell
curl.exe -i http://localhost:8080/actuator/health
curl.exe -i http://localhost:8080/actuator/health/readiness
curl.exe -i -u admin:admin123 http://localhost:8080/actuator/metrics
```

La métrica `academico.resumen.ejecuciones` aparece después de que se ejecute la primera tarea programada, cuyo retraso inicial es de 60 segundos:

```powershell
curl.exe -i -u admin:admin123 http://localhost:8080/actuator/metrics/academico.resumen.ejecuciones
```

Las cuentas incluidas son únicamente de laboratorio: `docente/docente123`, `admin/admin123`, `alumno/alumno123`, `ada@u.mx/alumno123` y `emmy@u.mx/alumno123`. No reutilices estas credenciales fuera del entorno local.

## Respuestas HTTP reproducibles

La API conserva CSRF para las operaciones que modifican estado. Este bloque obtiene un token y una cookie de sesión y crea un alumno; conserva `$session`, `$headers` y `$payload` para los siguientes casos:

```powershell
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$docente = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes('docente:docente123'))
$auth = @{ Authorization = "Basic $docente" }
$csrf = Invoke-RestMethod -Uri 'http://localhost:8080/api/v1/csrf' -Headers $auth -WebSession $session
$headers = @{
    Authorization = "Basic $docente"
    'X-CSRF-TOKEN' = $csrf.token
}
$marca = Get-Date -Format 'yyyyMMddHHmmss'
$payload = @{
    matricula = "U12-$marca"
    nombre = 'Ada Lovelace'
    correo = 'ada@u.mx'
} | ConvertTo-Json -Compress

$creacion = Invoke-WebRequest -UseBasicParsing -Method Post `
    -Uri 'http://localhost:8080/api/v1/alumnos' -Headers $headers `
    -WebSession $session -ContentType 'application/json' -Body $payload
$creacion.StatusCode
$alumnoId = ($creacion.Content | ConvertFrom-Json).id
$alumnoId
```

El primer resultado es **201 Created** y contiene el identificador generado.

Validación de campos (**400 Bad Request**):

```powershell
$invalido = @{
    matricula = "U12-MAL-$marca"
    nombre = ''
    correo = 'no-es-correo'
} | ConvertTo-Json -Compress
try {
    Invoke-WebRequest -UseBasicParsing -Method Post `
        -Uri 'http://localhost:8080/api/v1/alumnos' -Headers $headers `
        -WebSession $session -ContentType 'application/json' -Body $invalido
} catch {
    [int]$_.Exception.Response.StatusCode
}
```

Recurso inexistente (**404 Not Found**):

```powershell
$alumno = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes('alumno:alumno123'))
try {
    Invoke-WebRequest -UseBasicParsing `
        -Uri 'http://localhost:8080/api/v1/alumnos/99999999' `
        -Headers @{ Authorization = "Basic $alumno" }
} catch {
    [int]$_.Exception.Response.StatusCode
}
```

Matrícula duplicada (**409 Conflict**): repite exactamente la creación con el mismo token y cuerpo:

```powershell
try {
    Invoke-WebRequest -UseBasicParsing -Method Post `
        -Uri 'http://localhost:8080/api/v1/alumnos' -Headers $headers `
        -WebSession $session -ContentType 'application/json' -Body $payload
} catch {
    [int]$_.Exception.Response.StatusCode
}
```

Los dos rechazos de seguridad tienen causas diferentes: una solicitud anónima no tiene identidad (**401**); un docente autenticado no tiene el rol `ADMIN` (**403**):

```powershell
curl.exe -i http://localhost:8080/actuator/metrics
curl.exe -i -u docente:docente123 http://localhost:8080/actuator/metrics
```

## Acceso por propietario

El listado de alumnos sólo está disponible para `DOCENTE` y `ADMIN`. Para el detalle, un usuario `ALUMNO` sólo obtiene el registro cuyo correo coincide, sin distinguir mayúsculas, con su identidad autenticada; un intento de consultar el ID de otro alumno devuelve **404** para no confirmar su existencia. El propietario no se recibe como parámetro controlado por el cliente.

Después de crear el registro de ejemplo con correo `ada@u.mx`, verifica propietario y no propietario:

```powershell
$ada = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes('ada@u.mx:alumno123'))
$emmy = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes('emmy@u.mx:alumno123'))
Invoke-WebRequest -UseBasicParsing `
    -Uri "http://localhost:8080/api/v1/alumnos/$alumnoId" `
    -Headers @{ Authorization = "Basic $ada" }
try {
    Invoke-WebRequest -UseBasicParsing `
        -Uri "http://localhost:8080/api/v1/alumnos/$alumnoId" `
        -Headers @{ Authorization = "Basic $emmy" }
} catch {
    [int]$_.Exception.Response.StatusCode
}
```

La comparación por correo es una mejora didáctica. En producción conviene vincular una identidad estable del proveedor de autenticación con el propietario en la base de datos y aplicar ese filtro también en la consulta del repositorio.

## Fallo controlado de PostgreSQL y readiness

Con la aplicación arriba, detén PostgreSQL y consulta readiness con el rol administrador para ver el componente `db`:

```powershell
docker compose stop postgres
Start-Sleep -Seconds 8
curl.exe -i -u admin:admin123 http://localhost:8080/actuator/health/readiness
```

La aplicación responde **503 Service Unavailable** y el estado de readiness queda `DOWN`, porque el grupo incluye `readinessState` y `db`. Restaura PostgreSQL y verifica la recuperación:

```powershell
docker compose start postgres
Start-Sleep -Seconds 15
curl.exe -i -u admin:admin123 http://localhost:8080/actuator/health/readiness
```

Al recuperar la conexión, readiness vuelve a **200 OK**. El proceso de la aplicación permanece activo durante la interrupción; las operaciones que necesiten la base pueden fallar mientras PostgreSQL no esté disponible.

## Decisión sobre la caché

Se mantiene la caché `simple` de Spring (`ConcurrentMapCacheManager`) porque el ejercicio se ejecuta como una sola instancia y permite observar `@Cacheable` e invalidación sin desplegar otro servicio. Consultas de alumno y listado se cachean; crear, actualizar y eliminar invalidan ambas cachés y el `TransactionAwareCacheManagerProxy` difiere la invalidación hasta confirmar la transacción.

No es una decisión adecuada para escalar: la caché vive sólo en memoria, no tiene TTL ni límite, consume memoria según crece y distintas réplicas podrían responder con datos diferentes. Para producción evaluaría Redis o Caffeine con expiración/capacidad explícita y una estrategia de invalidación coherente entre instancias, según las métricas y requisitos de consistencia.

## Cierre

El apagado respeta el cierre graceful de Spring y da hasta 20 segundos por fase:

```powershell
docker compose down
```

Para iniciar de nuevo, repite `docker compose up -d`. El volumen de PostgreSQL conserva los datos entre inicios. Para borrar deliberadamente ese volumen y reiniciar la base desde cero:

```powershell
docker compose down -v
```
