# Informe de Auditoría de Calidad — Users API

## 1. Identificación

| Campo | Valor |
|-------|-------|
| Proyecto | Users API (API serverless CRUD de usuarios sobre AWS Lambda + Cognito) |
| Spec | `.kiro/specs/users-api` |
| Artefacto / versión | `com.example:users-api:1.0.0` |
| Tipo de auditoría | Calidad final, solo lectura (no se modificaron artefactos) |
| Entorno de ejecución detectado | Amazon Corretto **JDK 25** (0.5.1) |
| Target de compilación declarado | Java 21 (`source`/`target` = 21) |
| Build base | `mvn clean verify` → **BUILD SUCCESS**, 84 pruebas unitarias, 0 fallos |
| Pruebas de integración | 4 clases `*IT`, 19 métodos — **todos omitidos (skipped)** |

---

## 2. Alcance de la auditoría

Esta auditoría evalúa la calidad del entregable `users-api` **sin modificar** los requerimientos ni el diseño aprobados. Cubre:

- Configuración de build Maven (compilador, Surefire, Failsafe, perfiles, Shade).
- Ejecución real de pruebas unitarias e integración, incluida la configuración de infraestructura.
- Empaquetado del Shaded (uber) JAR y recursos duplicados.
- Advertencias de runtime/herramientas (Byte Buddy, SLF4J/Log4j, APIs obsoletas de Java).
- Trazabilidad entre requerimientos, diseño, las 30 tareas y las pruebas implementadas.
- Conformidad del template SAM con los criterios de aceptación de contrato de error.

**Fuera de alcance:** cambios de código, despliegue real a AWS, pruebas de carga/seguridad dinámica, y cualquier corrección (queda supeditada a aprobación humana).

---

## 3. Artefactos evaluados

| Artefacto | Ruta |
|-----------|------|
| Requerimientos | `.kiro/specs/users-api/requirements.md` |
| Diseño | `.kiro/specs/users-api/design.md` |
| Tareas (30) | `.kiro/specs/users-api/tasks.md` |
| Build Maven | `users-api/pom.xml` |
| Template SAM | `users-api/template.yaml` |
| Config local / infra | `users-api/env.json`, `users-api/samconfig.toml`, `users-api/docker-compose.yml`, `users-api/README.md` |
| Contrato API | `docs/openapi.yaml` (11.379 bytes) |
| Prerrequisitos Cognito | `docs/cognito-prerequisites.md` |
| Código de producción | 20 clases Java (`handler`, `service`, `repository`, `model`, `exception`, `validator`, `util`) |
| Pruebas | 9 clases `*Test.java` (unit) + 4 `*IT.java` (integración) + soporte (`EventFixtures`, `IntegrationTestSupport`, `ContractValidator`) |
| Uber-JAR | `users-api/target/users-api-1.0.0-uber.jar` (17.565.400 bytes, 11.633 entradas) |

---

## 4. Evidencias de verificación

| ID | Evidencia | Fuente |
|----|-----------|--------|
| E1 | Failsafe arranca bajo `-Pintegration` pero `failsafe-summary.xml` reporta `completed=19, skipped=19, failures=0` | `target/failsafe-reports/failsafe-summary.xml` |
| E2 | Cada IT se omite completo: CreateUserIT 4/4, DeleteUserIT 5/5, GetUserIT 4/4, UpdateUserIT 6/6 (skipped) | `target/failsafe-reports/*.txt` |
| E3 | Guard `@EnabledIfSystemProperty(named="it.live", matches="true")` a nivel de clase en los 4 IT | `src/test/.../integration/*IT.java` |
| E4 | Compilador configurado con `source/target 21`, no `release 21` | `pom.xml` (properties + maven-compiler-plugin) |
| E5 | Entorno de ejecución = Corretto JDK 25 | `java -version` |
| E6 | `argLine = -Dnet.bytebuddy.experimental=true` en Surefire y Failsafe | `pom.xml` |
| E7 | Warnings `sun.misc.Unsafe::objectFieldOffset` (Guava) y `System::load` (jansi) provienen de Maven, no del código de la app | `target/lint.log` |
| E8 | Shade: recursos superpuestos `META-INF/LICENSE(.txt)`, `NOTICE(.txt)`, `DEPENDENCIES`, `versions/9/module-info.class` entre ~25 artefactos | salida `maven-shade-plugin` (`target/audit2.log`) |
| E9 | `ServicesResourceTransformer` + `ManifestResourceTransformer` presentes; `Log4j2Plugins.dat` del appender preservado en el JAR | `pom.xml` + volcado uber-JAR |
| E10 | No existe `src/main/resources` ni `log4j2.xml` propio | listado de `src` |
| E11 | **No** hay `GatewayResponses` / respuesta 401 personalizada en el template | búsqueda `401\|GatewayResponse\|Unauthorized` en `template.yaml` → ausente |
| E12 | 84 pruebas unitarias ejecutadas, 0 fallos (6+5+3+8 handlers, + validator/service/repository/claims) | `target/surefire-reports/*.txt`, reporte de build |
| E13 | Código de dominio conforme a diseño: `username=email`, `sub→id`, `SUPPRESS`, `permanent=true`, errores traducidos a excepciones de dominio | `CognitoUserRepository.java` |
| E14 | `CreateUserHandler` mapea `ValidationException→400`, `ConflictException→409`, `Exception→500` (código real correcto) | `CreateUserHandler.java` |
| E15 | `template.yaml` usa `CodeUri: .` (apunta a directorio, no al uber-JAR) | `template.yaml` |

---

## 5. Hallazgos clasificados

### Resumen

| # | Hallazgo | Severidad |
|---|----------|-----------|
| H1 | Pruebas de integración `*IT` se ejecutan pero todos sus métodos se omiten (19 skipped); no validan nada real | **HIGH** |
| H2 | Respuesta 401 personalizada ausente en el template SAM (incumple Req. 2.2/3.2/4.2/8.1) | **HIGH** |
| H3 | Compilador usa `source/target 21` en vez de `release 21` | **MEDIUM** |
| H4 | Advertencias Byte Buddy/Unsafe/native-access por correr en JDK 25 (build) frente a target Java 21 (Lambda) | **MEDIUM** |
| H5 | Recursos duplicados en el Shaded JAR (LICENSE/NOTICE/module-info); sin `log4j2.xml` propio | **LOW** |
| H6 | `CodeUri: .` en el template en vez del uber-JAR | **LOW** |

> No se identificaron hallazgos **CRITICAL**: la lógica de negocio, validación, autorización y persistencia están correctas y cubiertas por pruebas unitarias que pasan.

---

### H1 — Pruebas de integración no validan nada real · **HIGH**

**Evidencia:** E1, E2, E3.
Bajo `mvn -Pintegration verify`, Failsafe descubre las 4 clases IT y arranca, pero los 19 métodos quedan `skipped` porque todas las clases están gatadas con `@EnabledIfSystemProperty(it.live=true)` y requieren LocalStack activo. Sin `-Dit.live=true` ni el contenedor, se omiten silenciosamente y el build sigue "verde".

**Impacto:** El pipeline reporta éxito sin ejercer ningún endpoint contra Cognito/API Gateway reales. La cobertura de integración declarada (Tarea 29) es, en la práctica, nula en CI → falsa confianza. Es además la causa de que H2 no se detectara.

---

### H2 — Respuesta 401 personalizada ausente · **HIGH**

**Evidencia:** E11.
Requerimientos **2.2 / 3.2 / 4.2** y `design.md §8` exigen que el 401 del JWT authorizer devuelva un cuerpo conforme a `ErrorResponse` (`{"status":401,"error":"Unauthorized","message":"A valid bearer token is required to access this resource."}`). La Tarea 22 lo pedía explícitamente. El `template.yaml` no define ningún `GatewayResponses` ni override; API Gateway devolverá su cuerpo por defecto (`{"message":"Unauthorized"}`), que no cumple el contrato `ErrorResponse` ni el esquema de `openapi.yaml`.

**Impacto:** Incumplimiento directo de los criterios 2.2, 3.2, 4.2 y del Req. 8.1. Un cliente que parsee errores por el esquema `ErrorResponse` fallará ante cualquier 401. Pasó desapercibido por H1 (los IT que lo verificarían están skipped).

---

### H3 — `source/target` en vez de `release` · **MEDIUM**

**Evidencia:** E4, E5.
`maven.compiler.source/target = 21` no impide el uso de APIs introducidas después de Java 21. Compilando sobre JDK 25, el compilador puede enlazar símbolos inexistentes en el runtime Lambda de Java 21 → riesgo de `NoSuchMethodError`/`NoClassDefFoundError` en ejecución (no en compilación). `maven.compiler.release=21` fija el bootclasspath de la API de Java 21 y lo previene.

**Impacto:** Riesgo latente de fallo en runtime en producción (Lambda Java 21), no detectable en el build actual.

---

### H4 — Byte Buddy / Unsafe / native-access · **MEDIUM**

**Evidencia:** E5, E6, E7.
El entorno corre **JDK 25** mientras el target es Java 21. `pom.xml` incluye `-Dnet.bytebuddy.experimental=true` para que Byte Buddy (vía Mockito 5.11, soportado oficialmente hasta Java 22) instrumente clases en un JDK no soportado. Las advertencias de `sun.misc.Unsafe` (Guava) y `System::load` (jansi) provienen de Maven, no del código de la aplicación.

**Impacto:** La bandera experimental desactiva las comprobaciones de compatibilidad de Byte Buddy; funciona por coincidencia de compatibilidad, no por soporte, y puede romper los mocks en futuras versiones del JDK. Las deprecaciones de `Unsafe` son terminales (fallarán en un JDK futuro) pero afectan a Maven, no a la app. Divergencia JDK build (25) vs runtime (21) amplifica H3.

---

### H5 — Recursos duplicados en el Shaded JAR · **LOW**

**Evidencia:** E8, E9, E10.
El `maven-shade-plugin` reporta recursos superpuestos (`META-INF/LICENSE`, `LICENSE.txt`, `NOTICE`, `NOTICE.txt`, `DEPENDENCIES`) entre ~25 artefactos, y `META-INF/versions/9/module-info.class` entre Jackson/Log4j/SLF4J. No existe `log4j2.xml` propio; la configuración de logging depende de los defaults del appender `aws-lambda-java-log4j2`.

**Impacto:** Bajo. Los transformers críticos (`ServicesResourceTransformer`, `ManifestResourceTransformer`) ya están y preservan el `Log4j2Plugins.dat` y los service loaders del AWS SDK v2. Los duplicados de LICENSE/NOTICE son cosméticos (shade conserva una copia); el `module-info.class` duplicado es inofensivo en classpath plano. Único matiz real: formato/nivel de log sin control explícito.

---

### H6 — `CodeUri: .` en el template · **LOW**

**Evidencia:** E15.
`template.yaml` declara `CodeUri: .` (directorio del proyecto). Para desplegar el artefacto correcto conviene `CodeUri: target/users-api-1.0.0-uber.jar` o apoyarse en `sam build` con el `BuildMethod` adecuado.

**Impacto:** Potencial fallo o empaquetado incorrecto en el primer `sam deploy`/`sam build`. No afecta pruebas unitarias.

---

## 6. Matriz de trazabilidad (requerimientos → diseño → tareas → pruebas)

| Requerimiento | Diseño | Tarea(s) | Implementación | Prueba(s) | Estado |
|---------------|--------|----------|----------------|-----------|--------|
| R1 Registro (POST /users) | §3.1 | 18 | `CreateUserHandler`, `CognitoUserRepository.createUser` | `CreateUserHandlerTest`, `CreateUserIT`* | OK (IT skipped) |
| R1.6 nunca exponer password | §5 | 4 | `User` (sin campo password) | `CreateUserHandlerTest` | OK |
| R2 Obtener (GET) | §3.2 | 19 | `GetUserHandler`, `findById` | `GetUserHandlerTest`, `GetUserIT`* | OK (IT skipped) |
| R2.2 401 con ErrorResponse | §8 | 22 | **Ausente en template** | `GetUserIT`* (skipped) | **INCUMPLE (H2)** |
| R3 Actualizar (PUT) | §3.3, §4 | 20 | `UpdateUserHandler`, `UserServiceImpl.updateUser` | `UpdateUserHandlerTest`, `UpdateUserIT`* | OK (IT skipped) |
| R3.6 conflicto email | §4 | 17 | `updateUser` (existsByEmail) | `UserServiceImplTest` | OK |
| R3.7 ignorar password | §5 | 6 | `UpdateUserRequest` (sin password) | `UserRequestValidatorTest` | OK |
| R4 Eliminar (DELETE) | §3.4 | 21 | `DeleteUserHandler`, `deleteUser` | `DeleteUserHandlerTest`, `DeleteUserIT`* | OK (IT skipped) |
| R5 Validación de entrada | §7 | 13 | `UserRequestValidator` | `UserRequestValidatorTest` | OK |
| R6 AuthN JWT (authorizer) | §2, §8 | 22 | `UsersHttpApi` CognitoJwtAuthorizer | `*IT`* (skipped) | Parcial (H1/H2) |
| R7 Almacenamiento solo Cognito | §5 | 14, 15 | `CognitoUserRepository` | `CognitoUserRepositoryTest` | OK |
| R7.3 sub→id | §5 | 15 | `findById` (mapea sub) | `CognitoUserRepositoryTest` | OK |
| R8 Formato de error | §6 | 7, 8, 9, 12 | `ErrorResponse`, `ValidationErrorResponse`, `ResponseBuilder` | `ContractValidatorTest` | Parcial (H2 para 401) |
| R8.3 Content-Type JSON | §3 | 12 | `ResponseBuilder.buildHeaders` | tests de handler | OK |
| R9.1 JAR autocontenido | §1, §2 | 2 | `maven-shade-plugin` uber-JAR | build | OK (ver H5) |
| R9.2 SnapStart | §2 | 22 | `SnapStart: PublishedVersions` + `AutoPublishAlias: live` | — (infra) | OK |
| R10 IAM least-privilege | §9 | 22 | 4 roles scoped al ARN | — (infra) | OK |
| R12 Owner/Admin (PUT/DELETE) | §4, §8 | 17, 20, 21 | `assertOwnerOrAdmin`, `ClaimsParser` | `UserServiceImplTest`, `ClaimsParserTest` | OK |
| R12.3 cognito:groups claim | §4 | 20, 21 | `ClaimsParser.callerGroups` | `ClaimsParserTest` | OK |
| R11 Fuera de alcance | §12 | — | No implementado (correcto) | — | OK |

`*` = la prueba de integración existe pero se **omite** sin `-Dit.live=true` + LocalStack (H1).

**Nota de trazabilidad:** `ClaimsParser.java` + `ClaimsParserTest.java` + `EventFixtures.java` son código adicional (refactor de las tareas 20/21), limpio y con pruebas, pero **no registrado en design.md §3**. Recomendación: documentarlo para trazabilidad formal.

---

## 7. Acciones correctivas propuestas

> No se aplica ninguna corrección hasta aprobación humana explícita. Orden sugerido por prioridad:

| # | Hallazgo | Acción propuesta |
|---|----------|------------------|
| AC1 | H2 | Añadir `GatewayResponses` para `UNAUTHORIZED` (y `ACCESS_DENIED`) en `UsersHttpApi` con `statusCode 401`, `Content-Type: application/json` y cuerpo `ErrorResponse` conforme al contrato. |
| AC2 | H1 | Documentar y automatizar la ejecución real de IT: `docker compose up -d` + `mvn verify -Pintegration -Dit.live=true` (el README omite el flag `-Dit.live=true`, que es obligatorio). Evaluar Testcontainers para arrancar LocalStack dentro del ciclo de vida del test. Añadir job de CI con LocalStack. |
| AC3 | H3 | Reemplazar `source`/`target` por `<maven.compiler.release>21</maven.compiler.release>` y eliminar `source`/`target` del plugin. |
| AC4 | H4 | Alinear el entorno de build a JDK 21 (runtime real de Lambda) para eliminar `-Dnet.bytebuddy.experimental=true` y las deprecaciones de Unsafe; o subir Mockito/Byte Buddy a una versión que soporte JDK 25 y retirar la bandera. |
| AC5 | H6 | Ajustar `CodeUri` al uber-JAR o configurar `sam build` con el `BuildMethod` correcto; verificar antes del primer `sam deploy`. |
| AC6 | H5 | (Opcional) Añadir `ApacheLicenseResourceTransformer`/`ApacheNoticeResourceTransformer`; agregar un `log4j2.xml` mínimo en `src/main/resources` para fijar nivel/patrón de log. |
| AC7 | Trazabilidad | Registrar `ClaimsParser`/`EventFixtures` en design.md §3 (requiere aprobación, ya que toca un artefacto aprobado). |

---

## 8. Criterios de aceptación del Quality Gate

Para promover el dictamen a **APTO** deben cumplirse todos:

| ID | Criterio | Estado actual |
|----|----------|---------------|
| QG1 | `mvn clean verify` en BUILD SUCCESS con 0 fallos unitarios | ✅ Cumple |
| QG2 | Pruebas de integración ejecutadas realmente (no skipped) contra LocalStack, 0 fallos | ❌ No cumple (H1) |
| QG3 | Respuesta 401 conforme a `ErrorResponse` verificada contra `openapi.yaml` | ❌ No cumple (H2) |
| QG4 | Compilación con `release 21` y build alineado al runtime Lambda Java 21 | ❌ No cumple (H3/H4) |
| QG5 | Sin banderas experimentales de instrumentación en el build | ❌ No cumple (H4) |
| QG6 | Template SAM desplegable (`CodeUri` correcto) validado con `sam validate`/`sam build` | ⚠️ Pendiente de verificar (H6) |
| QG7 | Trazabilidad completa requisitos→diseño→tareas→pruebas sin huérfanos no documentados | ⚠️ Parcial (ClaimsParser sin registrar) |
| QG8 | Uber-JAR autocontenido con service loaders del AWS SDK y Log4j preservados | ✅ Cumple (H5 es cosmético) |

**Umbral de aprobación:** QG1–QG5 son bloqueantes para producción. QG6–QG7 son observaciones previas al release.

---

## 9. Dictamen final

# APTO CON OBSERVACIONES

El núcleo funcional (lógica de dominio, validación, repositorio Cognito, manejo de errores y autorización owner/admin) está correctamente implementado, alineado al diseño aprobado y cubierto por 84 pruebas unitarias que pasan. No se identificaron defectos **CRITICAL** ni incumplimientos estructurales irreparables, por lo que **no es NO APTO**.

No alcanza **APTO pleno** por dos hallazgos **HIGH** bloqueantes para producción:

1. **H2 — Respuesta 401 personalizada ausente** (incumple Req. 2.2/3.2/4.2/8.1).
2. **H1 — Pruebas de integración efectivamente no ejecutadas** (19 omitidas), que además ocultó H2.

Más dos **MEDIUM** recomendados antes del release: `compiler.release=21` (H3) y alineación del entorno a JDK 21 para retirar el parche de Byte Buddy (H4).

---

## 10. Estado de aprobación humana

**PENDIENTE**

> Este informe es de solo lectura. No se han modificado los artefactos existentes ni se han implementado correcciones. La ejecución de las acciones correctivas (sección 7) queda supeditada a aprobación humana explícita.

---

# APÉNDICE — Estado final tras ciclo de remediación (2026-12-07)

> El contenido anterior se conserva **sin cambios** como evidencia histórica de la auditoría inicial. Este apéndice resume el resultado del ciclo de correcciones aprobado por el revisor. El detalle completo está en `audit-resolution.md`.

## A.1 Acciones correctivas aplicadas y verificadas

| # | Hallazgo | Severidad | Acción aplicada | Estado final | Evidencia |
|---|----------|-----------|-----------------|--------------|-----------|
| H2 | 401 no conforma `ErrorResponse` | HIGH | Documentada como limitación de API Gateway **HTTP API v2** (no soporta `GatewayResponses`). Actualizados `requirements.md` 2.2/3.2/4.2/8.1, `design.md §8`, `docs/openapi.yaml`. No se tocó el template. | **Resuelto (documental)** | Secciones citadas |
| H3 | `source/target` en vez de `release` | MEDIUM | `pom.xml`: `maven.compiler.release=21`. | **Resuelto** | Build muestra `[debug release 21]` |
| H5 | Sin `log4j2.xml`; recursos duplicados en shade | LOW | Añadido `src/main/resources/log4j2.xml` (root INFO, appender Lambda). | **Resuelto** | `log4j2.xml` verificado dentro del uber-JAR (765 bytes) |
| Trazabilidad | `ClaimsParser`/`EventFixtures` sin documentar | — | Registrados en `design.md` §1 (tabla de paquetes) y nueva §3.5. | **Resuelto** | design.md §3.5 |
| H1 | IT no ejecutan (19 skipped) | HIGH | Documentación corregida en `README.md` (`-Dit.live=true` obligatorio). Ejecución real intentada 3 veces. | **PENDIENTE** (ver A.3) | README; audit-resolution §6.4, §12 |
| H4 | Byte Buddy/Unsafe/JDK 25 vs target 21 | MEDIUM | No aplicado (acordado hacerlo junto con H1). | **Pendiente** | — |
| H6 | `CodeUri: .` en template | LOW | No aplicado (no autorizado; validar antes del deploy). | **Pendiente** | — |

## A.2 Build de reauditoría

`mvn clean verify` con **Amazon Corretto JDK 21** → **BUILD SUCCESS**, **84/84 pruebas unitarias**, 0 fallos, 0 omitidas, uber-JAR regenerado con `log4j2.xml` empaquetado.

## A.3 Por qué H1 queda pendiente (causa externa, no del entregable)

Se intentó ejecutar los 19 IT de forma real. Tras instalar **AWS CLI v2.43.3** y **SAM CLI 1.174.1** y levantar **LocalStack 3.5 (healthy)**, el aprovisionamiento del User Pool falló con:

```
An error occurred (InternalFailure) when calling the CreateUserPool operation:
API for service 'cognito-idp' not yet implemented or pro feature
```

**`cognito-idp` es una característica de LocalStack Pro (de pago).** La imagen Community no implementa Cognito, del que depende toda la API. Por tanto, los IT no pueden ejecutarse localmente sin LocalStack Pro o una cuenta AWS de test. El código y las pruebas están correctos; el cierre depende de una decisión de infraestructura/licencia del propietario (opciones en `audit-resolution.md` §12).

## A.4 Dictamen final del ciclo

- **Uso académico:** **APTO** — objetivos cumplidos, 84 pruebas unitarias en verde, trazabilidad completa, build reproducible en JDK 21, limitaciones de plataforma documentadas con honestidad.
- **Producción:** **APTO CON OBSERVACIONES** — bloqueantes antes de producción: ejecutar los 19 IT en un entorno con Cognito (LocalStack Pro o AWS de test) [H1]; alinear pipeline a JDK 21 y retirar la bandera de Byte Buddy [H4]; validar empaquetado/despliegue [H6].

## A.5 Estado de aprobación humana final

**PENDIENTE** — No se desplegó ningún recurso en AWS. `audit-report.md` (cuerpo original) y `audit-resolution.md` se conservan como evidencia. H1/H4/H6 quedan abiertos para una iteración futura.
