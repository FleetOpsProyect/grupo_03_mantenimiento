# FleetOps — Microservicio de Mantenimiento

Gestión del ciclo de vida de órdenes de trabajo de mantenimiento preventivo y correctivo para la flota vehicular corporativa de FleetCorp, garantizando trazabilidad, disponibilidad operativa y resiliencia en un ecosistema distribuido.

[![License](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Status](https://img.shields.io/badge/status-En%20Desarrollo-orange.svg)]()
[![Quality Gate](https://img.shields.io/badge/quality%20gate-passed-brightgreen.svg)]()
[![Coverage Backend](https://img.shields.io/badge/coverage%20backend-80%25-brightgreen.svg)]()
[![Java 21](https://img.shields.io/badge/Java-21%20LTS-orange.svg)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.3-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![Gradle](https://img.shields.io/badge/Gradle-9.8.2-blue.svg)](https://gradle.org/)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Supabase-blue.svg)](https://supabase.com/)
[![Flyway](https://img.shields.io/badge/Flyway-Migrations-red.svg)](https://flywaydb.org/)
[![AWS SNS/SQS](https://img.shields.io/badge/AWS-SNS%20%2F%20SQS-orange.svg)](https://aws.amazon.com/sqs/)
## Descripción

**FleetCorp / FleetOps** es una plataforma distribuida para la administración integral de flotas vehiculares comerciales y corporativas, compuesta por microservicios independientes que colaboran entre sí mediante APIs REST y eventos asíncronos:

| Módulo | Repositorio / Descripción |
|---|---|
| Mantenimiento | *(este repositorio)* |
| Vehículos | Microservicio de gestión de unidades de flota, estados operativos y telemetría |
| Incidentes | Microservicio de reporte y gestión de colisiones, siniestros y fallas en ruta |
| Asignaciones | Microservicio de programación de rutas, conductores y disponibilidad operativa |
| Notificaciones | Despacho de alertas a técnicos, administradores y conductores |

Este repositorio implementa el **microservicio de Mantenimiento**: encargado de administrar la trazabilidad completa de las órdenes de trabajo tanto preventivas como correctivas. Incorpora un motor de inspección multicriterio (tiempo y kilometraje) ejecutado automáticamente mediante un *Scheduler* diario con compensación, una bitácora técnica cronológica con soporte para registros de avance y novedades, asignación y consulta de técnicos de mantenimiento, y comunicación asíncrona desacoplada con el ecosistema a través del estándar **CloudEvents v1.0** sobre **AWS SNS / SQS**, utilizando el patrón **Transactional Outbox** y tolerancia a fallos con **Resilience4j Circuit Breaker**.

## Arquitectura

```text
[ Clientes / Administrador / Técnicos ]
                 ↓
       [ API Gateway FleetOps ] ←── Punto de entrada centralizado
                 |                  Enrutamiento · Autenticación JWT · Rate Limiting
                 ↓ (HTTP / REST)
┌──────────────────────────────────────────────────────────────────────────┐
│             Microservicio de Mantenimiento (Spring Boot 3.4)             │
│                                                                          │
│  [ Inbound Adapters ]                                                    │
│   - REST Controllers (/maintenance, /technicians)                        │
│   - SQS Consumer (@SqsListener: incidente.reportado)                        │
│   - Scheduled Tasks (@Scheduled cron 02:00 AM)                           │
│                              ↓                                           │
│  [ Domain & Application Layer (Java 21 Puro) ]                           │
│   - Casos de Uso (Inbound Ports)                                         │
│   - Agregados de Dominio (MaintenanceOrder, Rules, Logs, Technicians)    │
│   - Contratos de Persistencia e Integración (Outbound Ports)             │
│                              ↓                                           │
│  [ Outbound Adapters ]                                                   │
│   - JPA Persistence (Hibernate + Repositorios Spring Data)               │
│   - HTTP Client a MS Vehículos (Resilience4j Circuit Breaker)           │
│   - Event Publisher (AWS SNS Outbox Relay con SKIP LOCKED)               │
└───────────────────────┬──────────────────────────┬───────────────────────┘
                        ↓                          ↓
         [ Base de Datos (PostgreSQL) ]   [ AWS SNS / SQS ]
          (Supabase Pooler o Local)        (Tópicos SNS y Colas SQS)
```

### Decisiones arquitectónicas

| Capa | Patrón | Tecnología |
|---|---|---|
| Dominio | Arquitectura Hexagonal / DDD | Java 21 puro sin dependencias de Spring Boot |
| Casos de Uso | Ports and Adapters (Inbound / Outbound) | Interfaces en `port/in` y `port/out` |
| Entrada Web | REST Controllers + DTOs + Global Exception Handler | Spring Web MVC + Springdoc OpenAPI 2.8 |
| Entrada Asíncrona | Message Consumer (SQS Queue) | Spring Cloud AWS (`@SqsListener`) + CloudEvents v1.0 |
| Programación | Tareas programadas con compensación | Spring `@Scheduled` (`0 0 2 * * *`) |
| Persistencia | Repository Pattern + Transactional Outbox | Spring Data JPA + Hibernate 6 + Flyway |
| Integración HTTP | Circuit Breaker con ventana móvil y degradación | Resilience4j + RestClient |
| Publicación de Eventos | Outbox Relay con `FOR UPDATE SKIP LOCKED` | Spring Cloud AWS (`SnsTemplate`) |

## Enlaces a Documentación

Puedes consultar la documentación técnica extendida y los artefactos de diseño en el repositorio:

- **Decisiones Arquitectónicas y Observaciones:** [`solution/decisiones_y_observaciones.md`](solution/decisiones_y_observaciones.md)
- **Guía de Contribución y Flujo de Trabajo:** [`CONTRIBUTING.md`](CONTRIBUTING.md)
- **Documento de Arquitectura de Software (DAS V0.4):** `solution/MANTENIMIENTO_DAS_V_0_4.docx`
- **Product Backlog y Matriz de Historias de Usuario:** `solution/Mantenimiento_ProductBacklogV2.0.xlsx`
- **Matriz de Endpoints y Eventos:** `solution/FleetOps_Endpoints_y_Eventos_Modulo_Mantenimiento.xlsx`
- **Definición de Contratos de Eventos:** `solution/Definicion de eventos.docx`

## Stack tecnológico

### Backend
| Tecnología | Versión | Uso |
|---|---|---|
| Java | 21 LTS | Lenguaje principal (núcleo de dominio puro y adaptadores) |
| Spring Boot | 3.4.3 | Framework empresarial para inyección de dependencias y configuración |
| Spring Data JPA | 3.4.x | Mapeo objeto-relacional y persistencia |
| Flyway | 10.x | Control de versiones y migraciones automatizadas de esquemas de BD |
| AWS SNS / SQS | 3.3.0 (Spring Cloud AWS) | Mensajería asíncrona para eventos CloudEvents v1.0 |
| Resilience4j | 2.x | Tolerancia a fallos y Circuit Breaker para llamadas a MS Vehículos |
| Springdoc OpenAPI | 2.8.5 | Generación de contratos interactivos Swagger UI / OpenAPI 3.0 |

### Integración y Servicios Satélite
| Servicio / Módulo | Protocolo | Uso |
|---|---|---|
| MS Vehículos | HTTP / REST | Consulta de kilometraje, existencia y bloqueo a `EN_MANTENIMIENTO` |
| MS Incidentes | AWS SQS | Evento entrante `incidente.reportado` para órdenes correctivas |
| MS Vehículos | AWS SNS | Evento saliente `mantenimiento.finalizado` para reactivar flota |

Endpoints de MS Vehículos que consume este servicio:

| Endpoint | Uso |
|---|---|
| `GET /vehicles/{id}` | HU-01 (regla de alcance `VEHICULO`) y HU-03: el vehículo debe existir. Un vehículo dado de baja (`deleted: true` o estado `DELETED`) se trata como inexistente y responde `404 VEHICLE_NOT_FOUND` |
| `GET /vehicles?status=ACTIVE&page=0&size=100` | HU-02: flota activa para el scheduler preventivo (páginas desde 0) |
| `PUT /vehicles/{id}/status` | HU-02, HU-03 y HU-04: body `{"status": "IN_MAINTENANCE", "maintenance_id": "<uuid>"}`, idempotente por `maintenance_id` |

### Infraestructura y datos
| Tecnología | Versión | Uso |
|---|---|---|
| PostgreSQL | 15+ / 16 | Base de datos relacional (Supabase Session Pooler o PostgreSQL local) |
| AWS SNS / SQS | — | Tópicos y colas administradas para mensajería asíncrona |
| Docker & Docker Compose | v2+ | Contenerización y orquestación local y de producción |
| AWS EC2 | Amazon Linux 2023 | Servidor de despliegue continuo en la nube |
| Docker Hub | — | Registro centralizado de imágenes de producción |
| GitHub Actions | — | Pipelines automatizados de CI y CD |
| SonarCloud & JaCoCo | — | Quality Gate, análisis estático y cobertura de pruebas ($\ge 80\%$) |

## Requisitos previos

Antes de ejecutar el microservicio, asegúrate de contar con:

- **Java Development Kit (JDK)**: OpenJDK 21 LTS (Eclipse Temurin recomendado).
- **Gradle**: 9.x (opcional, ya que se incluye el wrapper `./gradlew` y `.\gradlew.bat`).
- **Docker & Docker Compose**: v2.27+ para ejecución local en contenedores.
- **Base de datos PostgreSQL**: Instancia local accesible o proyecto en la nube (ej. Supabase).
- **Cuenta AWS (SNS / SQS)**: Tópico SNS y cola SQS configurados (o LocalStack para pruebas locales).

---

## Inicio rápido (Quick Start)

### 1. Clonar el repositorio
```bash
git clone https://github.com/FleetOpsProyect/grupo_03_mantenimiento.git
cd grupo_03_mantenimiento
```

### 2. Configurar la base de datos

Crea una base de datos PostgreSQL dedicada para el microservicio (por ejemplo `fleetops_maintenance`) en tu servidor local o en tu proveedor en la nube (como Supabase).

> Las migraciones de estructura de tablas y datos iniciales se ejecutan automáticamente al arrancar la aplicación a través de **Flyway** (`src/main/resources/db/migration`).

### 3. Configurar variables de entorno

Copia la plantilla base de variables de entorno:
```bash
cp .env.example .env
```

Edita el archivo `.env` y configura tus valores de conexión locales o de nube:

```properties
PORT=8083

# Base de datos PostgreSQL (Supabase Session Pooler o PostgreSQL local)
SPRING_DATASOURCE_URL=jdbc:postgresql://<host-db>:<puerto>/<nombre-db>?sslmode=require
SPRING_DATASOURCE_USERNAME=<tu-usuario-db>
SPRING_DATASOURCE_PASSWORD=<tu-contraseña-db>

# Mensajería Asíncrona (AWS SNS / SQS)
AWS_REGION=us-east-2
AWS_ACCESS_KEY_ID=<tu-access-key-id>
AWS_SECRET_ACCESS_KEY=<tu-secret-access-key>
AWS_SNS_TOPIC_ARN=arn:aws:sns:us-east-2:<account-id>:fleetops-maintenance-events
AWS_SQS_INCIDENT_QUEUE=fleetops-maintenance-incidents

# Integración con Microservicio de Vehículos
VEHICLES_SERVICE_URL=http://<host-vehiculos>:8081

# Llamadas entre servicios por el API Gateway (opcional; si falta alguna, todo va directo a VEHICLES_SERVICE_URL)
API_GATEWAY_URL=https://<id>.execute-api.us-east-1.amazonaws.com
M2M_TOKEN_URL=https://<dominio-cognito>.auth.us-east-1.amazoncognito.com/oauth2/token
M2M_CLIENT_ID=<client-id-de-mantenimiento>
M2M_CLIENT_SECRET=<client-secret-de-mantenimiento>

# Autenticación: User Pool de Cognito que emite los tokens (opcional, este es el valor por defecto)
COGNITO_ISSUER_URI=https://cognito-idp.us-east-1.amazonaws.com/us-east-1_dQAlPTB23
```

#### Llamadas a MS Vehículos por el API Gateway

Con `API_GATEWAY_URL` y las tres variables `M2M_*` configuradas, las consultas a MS Vehículos
(`GET /vehicles` y `GET /vehicles/{id}`, que usan la inspección preventiva, la orden manual y la
asignación de placa) van por el API Gateway con un token de servicio (OAuth2 *client credentials*):

- El token se pide a `M2M_TOKEN_URL`, se guarda en memoria y se reutiliza hasta 5 minutos antes de
  vencer: Cognito cobra cada token emitido.
- Si el Gateway responde 403, se pide un token nuevo **una sola vez** y se reintenta. Un segundo 403
  significa que a la credencial le falta el scope de esa ruta: se registra como error, sin reintentar.
- El cambio de estado (`PUT /vehicles/{id}/status`) y el health check siguen **directos** contra
  `VEHICLES_SERVICE_URL`, porque la credencial de servicio todavía no tiene el scope de escritura.
  Cuando lo tenga, ese cambio de estado también puede pasar por el Gateway.
- Si falta `API_GATEWAY_URL` o alguna variable `M2M_*`, todas las llamadas van directas y sin token
  (desarrollo local y pruebas).

#### Autenticación con Cognito

Todas las rutas del API exigen el header `Authorization: Bearer <token>` con un JWT emitido por el
User Pool configurado en `COGNITO_ISSUER_URI`. El servicio valida la firma, la expiración y el
emisor del token, y toma los roles del claim `cognito:groups`:

| Grupo de Cognito | Rutas |
|------------------|-------|
| `FLEET_ADMIN` | `POST/GET /maintenance`, `PUT /maintenance/{id}/technician`, `/maintenance/rules`, `POST /maintenance/inspections`, `/technicians` |
| `MAINTENANCE_TECHNICIAN` | `GET /maintenance/my_orders`, `PUT /maintenance/{id}/status`, `POST /maintenance/{id}/logs` |
| Ambos | `GET /maintenance/{id}` |

- Sin token o con un token inválido: `401`. Con un token válido sin el grupo requerido: `403`.
- Swagger UI y Actuator no requieren token. En Swagger UI, el botón **Authorize** recibe el token.
- Sin `COGNITO_ISSUER_URI` se usa el User Pool de FleetOps (`us-east-1_dQAlPTB23`, región `us-east-1`).
- Para probar en local se usa un token real de un usuario de prueba del User Pool.

#### Consultas del administrador

| Endpoint | Parámetros opcionales |
|----------|-----------------------|
| `GET /maintenance` (HU-05) | `estado` (`PROGRAMADO_PENDIENTE`, `EN_PROCESO`, `COMPLETADO`), `tipo_mantenimiento` (`PREVENTIVO`, `CORRECTIVO`), `vehiculo_id`, `tecnico_id`, `page` (1), `size` (20, máximo 100) |
| `GET /technicians` | `is_active` (`true` o `false`), `page` (1), `size` (20, máximo 100) |
| `GET /maintenance/rules` (complemento de HU-01) | `scope_type` (`GLOBAL`, `CATEGORIA`, `VEHICULO`), `is_active`, `page` (1), `size` (20, máximo 100) |

Los filtros se combinan entre sí; un valor inválido responde `400` indicando el campo.

`PUT /maintenance/rules/{id}` (complemento de HU-01) edita una regla. `mileage_interval_km` y
`time_interval_days` son obligatorios; sin `routine_description` o `is_active` se conservan los valores
actuales. El alcance y su objetivo (categoría o vehículo) no se editan. Umbrales fuera de rango
responden `422`, y reactivar una regla cuando ya hay otra activa para el mismo alcance responde `409`.

`POST /maintenance/inspections` (HU-02) ejecuta en el momento la inspección preventiva que el scheduler
corre cada día (`SCHEDULER_CRON`, 02:00 por defecto): evalúa la flota activa de MS Vehículos contra las
reglas y crea las órdenes de los vehículos que cumplen un umbral. No lleva cuerpo y responde `204` al
terminar. Si ya hay una inspección en curso (manual o programada) responde `409 INSPECTION_IN_PROGRESS`,
y si MS Vehículos no responde, `503`. Para usarlo desde el API Gateway hay que registrar la ruta y
agregarla al catálogo del autorizador con el rol `FLEET_ADMIN`.

#### Técnicos y Cognito

Las credenciales de los técnicos viven en Cognito; la base de datos solo guarda sus datos de negocio.
Cada usuario técnico de Cognito tiene el atributo `custom:technician_id` (solo lectura) con el `id` del
técnico en esta base de datos. Alta de un técnico:

1. Registrar el técnico con `POST /technicians` (rol `FLEET_ADMIN`) y guardar el `id` de la respuesta:

   ```json
   {"name": "Técnico Demo", "email": "tecnico.demo@fleetops.test", "phone_number": "3001234567"}
   ```

2. El registro guarda en el outbox el evento `maintenance_technician_registered_event` (ver "Registro de técnicos
   y Cognito"). El componente dueño del User Pool lo consume, crea el usuario con `custom:technician_id`, lo agrega
   al grupo `MAINTENANCE_TECHNICIAN` y Cognito le envía al técnico la invitación con su contraseña temporal. Este
   servicio no necesita permisos sobre el User Pool.

   Mientras ese consumidor no exista, el usuario se crea a mano con ese `id`:

   ```bash
   aws cognito-idp admin-create-user --user-pool-id us-east-1_dQAlPTB23 \
     --username tecnico.demo@fleetops.test \
     --user-attributes Name=email,Value=tecnico.demo@fleetops.test Name=email_verified,Value=true \
                       Name=custom:technician_id,Value=<id del técnico> \
     --temporary-password '<contraseña temporal>' \
     --message-action SUPPRESS

   aws cognito-idp admin-add-user-to-group --user-pool-id us-east-1_dQAlPTB23 \
     --username tecnico.demo@fleetops.test --group-name MAINTENANCE_TECHNICIAN
   ```

Con un token de técnico, el servicio toma su identidad de `custom:technician_id`:

- `GET /maintenance/my_orders` lista solo sus órdenes; `technician_id` / `tecnico_id` se ignoran.
- `PUT /maintenance/{id}/status` y `POST /maintenance/{id}/logs` responden `422 TECHNICIAN_NOT_ASSIGNED`
  si la orden no está asignada a ese técnico. El autor del avance es siempre el técnico del token.
- Un token de técnico sin `custom:technician_id` válido responde `403 TECHNICIAN_IDENTITY_MISSING`.
- El atributo `custom:*` viaja en el **ID token** de Cognito; el access token no lo incluye.

> [!CAUTION]
> **Solo para pruebas:** `DEV_FALLBACK_TECHNICIAN_ID=<id de un técnico registrado>` hace que un técnico cuyo
> token no trae `custom:technician_id` actúe como ese técnico, en lugar de recibir `403`. Mientras esté
> definida, **todos** los técnicos sin el atributo actúan como ese mismo técnico (el servicio lo advierte en
> el log al arrancar). El atributo del token siempre tiene prioridad, un valor que no sea UUID impide
> arrancar y la variable vacía (valor por defecto) lo desactiva. Quitarla en cuanto Cognito asigne el atributo.

#### Registro de técnicos y Cognito

`POST /technicians` guarda el técnico y, en la misma transacción, el evento `maintenance_technician_registered_event`
(subject `mantenimiento.tecnico.registrado`, atributo `event_type` para filtrar). La entrega es **al menos una vez**.

```json
{
  "event_id": "8b1e...",
  "event_type": "maintenance_technician_registered_event",
  "occurred_at": "2026-12-09T15:30:00Z",
  "data": {
    "technician_id": "7d3f...",
    "email": "ana.gomez@fleetops.test",
    "name": "Ana Gómez",
    "phone_number": "+573001234567"
  }
}
```

- `phone_number` puede ser `null`. Cognito lo exige en formato E.164 (`+57...`); si no lo cumple, el consumidor lo omite.
- El evento **no** lleva contraseña, grupo ni nombre de usuario, a propósito:
  - Cognito genera la contraseña temporal y envía la invitación cuando `AdminCreateUser` se llama sin `TemporaryPassword`;
  - el consumidor agrega siempre al grupo `MAINTENANCE_TECHNICIAN`, fijo en su código, para que nadie que publique en el topic pueda pedir `FLEET_ADMIN`.
- El consumidor debe ser idempotente: ante `UsernameExistsException` verifica que `custom:technician_id` coincida y da el evento por procesado.

> [!WARNING]
> El archivo `.env` contiene credenciales privadas, se encuentra protegido por `.gitignore` y **nunca** debe comitearse al repositorio.

### 4. Ejecutar el microservicio

#### Opción A: Ejecución local con Gradle
```powershell
# En Windows PowerShell:
.\gradlew.bat bootRun

# En Linux / macOS / Bash:
./gradlew bootRun
```

#### Opción B: Ejecución contenerizada con Docker Compose
```bash
docker compose -f docker-compose.local.yml up --build -d
```

### 5. Verificar que todo está corriendo

Una vez iniciado el microservicio, verifica los endpoints principales:

| Endpoint | Descripción | URL |
|---|---|---|
| **API Base** | Recurso principal de órdenes | http://localhost:8083/maintenance |
| **Health Check** | Estado del servicio y de sus componentes (`db`, `vehicles`, `diskSpace`) | http://localhost:18001/actuator/health |
| **Readiness** | Sonda usada por el `HEALTHCHECK` de Docker (no incluye MS Vehículos) | http://localhost:18001/actuator/health/readiness |
| **Métricas Prometheus** | Métricas de la API, JVM, pool de conexiones, Circuit Breaker y `app_health_status` | http://localhost:18001/actuator/prometheus |
| **Swagger UI** | Documentación interactiva OpenAPI | http://localhost:8083/swagger-ui/index.html |
| **OpenAPI Spec** | Especificación JSON de la API | http://localhost:8083/v3/api-docs |

> El Actuator responde en un puerto de gestión propio (`MANAGEMENT_PORT`, por defecto `18001`), separado del puerto de la API. En producción ese puerto solo debe estar abierto en el Security Group para la IP de monitoreo. Dentro del contenedor de producción los logs salen en JSON (formato ECS) para que Loki los indexe.

### Ciclo de vida de una orden (HU-08)

| Paso | Endpoint | Body | Respuestas |
|---|---|---|---|
| Asignar técnico | `PUT /maintenance/{id}/technician` | `{"tecnico_id": "<uuid>"}` | 200, 400, 404 (orden o técnico), 409 (orden finalizada), 422 (técnico inactivo) |
| Iniciar | `PUT /maintenance/{id}/status` | `{"estado": "EN_PROCESO"}` | 200, 400, 404, 409 (transición inválida) |
| Completar | `PUT /maintenance/{id}/status` | `{"estado": "COMPLETADO"}` | 200, 400, 404, 409, 422 (sin técnico asignado) |

Las rutas son solo en inglés (decisión #1 de `solution/decisiones_y_observaciones.md`); `estado` acepta también `IN_PROGRESS` / `COMPLETED`.

Al completar, la orden y el evento `maintenance_completed_event` se guardan en la **misma transacción** (tabla `outbox_message`). El relay del outbox (`scheduler.outbox-relay.fixed-delay-ms`, 5 s por defecto) lo publica en el topic SNS estándar con el atributo `event_type` (los suscriptores filtran por él; si el topic fuera `.fifo`, también envía `MessageGroupId = vehicle_id` y `MessageDeduplicationId = event_id`); MS Vehículos lo consume para reactivar el vehículo. Si SNS falla, el mensaje se reintenta con backoff y queda `FAILED` tras 3 intentos. Con SNS deshabilitado (`AWS_SNS_ENABLED=false`) el relay no corre y los eventos quedan pendientes.

```json
{
  "event_id": "b3c1...",
  "event_type": "maintenance_completed_event",
  "occurred_at": "2026-12-01T20:00:00Z",
  "data": {
    "maintenance_id": "4f9a...",
    "vehicle_id": "018f...",
    "plate": "ABC123",
    "maintenance_type": "CORRECTIVO",
    "incident_id": "4b6c...",
    "completed_at": "2026-12-01T20:00:00Z"
  }
}
```

`plate` es la placa que devolvió MS Vehículos al crear la orden (se guarda en `maintenance_order.vehicle_plate`). Es opcional: no aparece en órdenes creadas antes de guardarla ni si Vehículos no respondió al crear una orden correctiva por incidente.

`incident_id` solo aparece en órdenes correctivas originadas por un incidente.

### Asignación de técnico y evento para Notificaciones

Toda orden nueva (inspección preventiva, incidente u orden manual) recibe técnico al crearse:

- Si el administrador eligió uno en la orden manual, se conserva (`MANUAL`).
- Si no, se asigna **el técnico activo con menos órdenes abiertas** (`PROGRAMADO_PENDIENTE` + `EN_PROCESO`); en un empate, el que tuvo actividad en órdenes hace más tiempo (primero quien nunca tuvo órdenes) (`AUTOMATIC`).
- Si no hay técnicos activos, la orden se crea sin asignar. El reparto es aproximado: dos órdenes creadas al mismo tiempo pueden caerle al mismo técnico.

El administrador puede cambiar el técnico con `PUT /maintenance/{id}/technician` mientras la orden no esté completada ni cancelada.

Cada asignación guarda en el outbox el evento `maintenance_technician_assigned_event` (subject `mantenimiento.tecnico.asignado`, atributo `event_type` para filtrar). No se emite si se reasigna el mismo técnico ni si la orden queda sin técnico. La entrega es **al menos una vez** y sin orden garantizado: el consumidor debe deduplicar por `event_id` y, para una misma `maintenance_id`, ignorar eventos con un `occurred_at` anterior al último procesado.

```json
{
  "event_id": "3f6c...",
  "event_type": "maintenance_technician_assigned_event",
  "occurred_at": "2026-12-08T20:15:00Z",
  "data": {
    "maintenance_id": "9ff2...",
    "vehicle_id": "05c2...",
    "plate": "ABC123",
    "maintenance_type": "PREVENTIVO",
    "status": "PROGRAMADO_PENDIENTE",
    "description": "Cambio de aceite y filtros",
    "reason": "KILOMETRAJE_SUPERADO",
    "assigned_workshop": null,
    "assignment_origin": "AUTOMATIC",
    "technician": { "id": "7d3f...", "name": "Técnico Demo", "email": "tecnico.demo@fleetops.test" },
    "previous_technician": null
  }
}
```

| Campo | Puede ser null | Notas |
|---|---|---|
| `plate` | sí | Órdenes anteriores a guardar la placa, o Vehículos no respondió. |
| `maintenance_type` | no | `PREVENTIVO` \| `CORRECTIVO` |
| `status` | no | `PROGRAMADO_PENDIENTE` \| `EN_PROCESO` |
| `reason` | sí | Solo en preventivas: `KILOMETRAJE_SUPERADO` \| `TIEMPO_VENCIDO` \| `AMBOS_CRITERIOS_SUPERADOS` |
| `assigned_workshop` | sí | |
| `assignment_origin` | no | `AUTOMATIC` \| `MANUAL` |
| `technician` | no | `id`, `name`, `email` del técnico asignado (destinatario del correo). |
| `previous_technician` | sí | Solo en una reasignación del administrador. |

El evento `mantenimiento.preventivo.requerido` lleva además `placa` y `tecnico_id` (ambos opcionales, informativos). El correo al técnico debe salir solo del evento de asignación, para no duplicar avisos.

### Auditoría de acciones críticas

Cada acción que modifica datos queda registrada en la tabla `access_audit_log` (las consultas `GET` no se auditan):

| Método y ruta | `action` |
|---|---|
| `POST /maintenance` | `CREATE_MANUAL_ORDER` |
| `PUT /maintenance/{id}/status` | `UPDATE_ORDER_STATUS` |
| `PUT /maintenance/{id}/technician` | `ASSIGN_TECHNICIAN` |
| `POST /maintenance/{id}/logs` | `ADD_ORDER_LOG` |
| `POST /maintenance/inspections` | `RUN_PREVENTIVE_INSPECTION` |
| `POST /maintenance/rules` | `CREATE_PREVENTIVE_RULE` |
| `PUT /maintenance/rules/{id}` | `UPDATE_PREVENTIVE_RULE` |
| `POST /technicians` | `REGISTER_TECHNICIAN` |

Cada registro guarda el actor (`actor_type` = rol; `actor_id` = `custom:technician_id` para técnicos o el `sub` de Cognito para el resto; `actor_email`), la ruta, el método, la IP del cliente (primer valor de `X-Forwarded-For`), el User-Agent, el resultado (`SUCCESS`, `DENIED` para 401/403, `FAILURE` para otros errores) y `details` con el código HTTP. Los intentos rechazados por autorización también quedan registrados. Nunca se guarda el cuerpo de la petición, y si la auditoría falla la respuesta al cliente no cambia.

```sql
SELECT created_at, actor_type, actor_email, action, resource_accessed, status_result, details
FROM access_audit_log ORDER BY created_at DESC LIMIT 20;
```

## Comandos útiles

### Backend (Gradle)

Para Windows PowerShell usa `.\gradlew.bat` (en Linux/macOS usa `./gradlew`):

| Acción | Comando |
|---|---|
| **Compilar código fuente** | `.\gradlew.bat compileJava` |
| **Compilar código y pruebas** | `.\gradlew.bat testClasses` |
| **Ejecutar pruebas unitarias e integración** | `.\gradlew.bat test` |
| **Generar reporte HTML JaCoCo** | `.\gradlew.bat jacocoTestReport` |
| **Validar cobertura mínima ($\ge 80\%$)** | `.\gradlew.bat jacocoTestCoverageVerification` |
| **Análisis de estilo (Checkstyle)** | `.\gradlew.bat checkstyleMain checkstyleTest` |
| **Verificación integral (Build + Test + Quality)** | `.\gradlew.bat check` |
| **Iniciar aplicación localmente** | `.\gradlew.bat bootRun` |
| **Generar archivo JAR ejecutable** | `.\gradlew.bat bootJar -x test` |
| **Limpiar artefactos generados** | `.\gradlew.bat clean` |

## Estructura del repositorio

```text
grupo_03_mantenimiento/
├── .github/
│   └── workflows/                # Pipelines CI/CD (ci.yml, cd.yml, qodo-review.yml)
├── gradle/wrapper/               # Wrapper portable de Gradle
├── solution/                     # Documentación de diseño, DAS, backlog y matrices
│   ├── decisiones_y_observaciones.md
│   ├── MANTENIMIENTO_DAS_V_0_3.docx
│   └── Mantenimiento_ProductBacklogV2.0.xlsx
├── src/
│   ├── main/
│   │   ├── java/co/edu/univalle/fleetops/mantenimiento/
│   │   │   ├── domain/           # Núcleo: entidades, excepciones y puertos (Hexágono)
│   │   │   └── infrastructure/   # Adaptadores web, scheduler, messaging y persistencia
│   │   └── resources/
│   │       ├── db/migration/     # Scripts Flyway (V1__init.sql, V2__schema_fixes.sql)
│   │       └── application.yaml  # Configuración principal Spring Boot
│   └── test/                     # Pruebas unitarias, integración y arquitectura
├── .dockerignore                 # Exclusiones de contexto Docker
├── .env.example                  # Plantilla genérica y segura de variables de entorno
├── .gitignore                    # Exclusiones de control de versiones Git
├── build.gradle                  # Configuración de dependencias, JaCoCo, Sonar y Checkstyle
├── checkstyle.xml                # Reglas de estilo de código Java
├── CONTRIBUTING.md               # Guía de contribución y flujo de trabajo en equipo
├── docker-compose.local.yml      # Despliegue en contenedor para desarrollo local
├── docker-compose.prod.yml       # Orquestación de producción para AWS EC2
├── Dockerfile                    # Construcción multi-stage de imagen Docker
├── LICENSE                       # Licencia MIT del proyecto
└── README.md                     # Documentación principal
```

## Estado del proyecto

| Sprint | Estado | Descripción |
|---|---|---|
| **S0** |  Completado | Arquetipo base, arquitectura hexagonal, CI/CD con SonarCloud, DevOps inicial y DAS |
| **S1** |  Completado | HU-01 (Reglas preventivas), HU-02 (Scheduler diario multicriterio), HU-03 (Órdenes manuales) y HU-04 (Consumo de incidentes) |
| **S2** |  Planificado | HU-05 (Consulta y filtros dinámicos), HU-06 (Detalle y bitácora), HU-07 (Órdenes asignadas al técnico) |
| **S3** |  En progreso | HU-08 (Finalización de orden y reactivación vía Outbox) completada; HU-09 (Bitácora de avances técnicos) planificada |
| **S4** |  Planificado | Pruebas de estrés y carga, observabilidad integral y consolidación de release para producción |

## Flujo de trabajo

Consulta [`CONTRIBUTING.md`](CONTRIBUTING.md) para el detalle normativo completo. Resumen operativo:

1. **Trabajar en rama personal:** cada integrante dispone de su propia rama (`DAR`, `jsfv`, `jss`, `nco`).
2. **Validar localmente (`Gate 1`):** compilar, ejecutar Checkstyle, pruebas unitarias y verificar cobertura JaCoCo $\ge 80\%$.
3. **Push y Pull Request:** publicar cambios y abrir PR hacia la rama `develop`.
4. **Verificación automatizada (`Gate 2`):** el pipeline de GitHub Actions (`ci.yml`) ejecuta pruebas, valida cobertura, corre SonarCloud y el agente Qodo AI (`qodo-review.yml`) audita el PR.
5. **Merge a `develop`:** resolver observaciones y realizar *Squash and Merge*.
6. **Cierre de Sprint a `main`:** PR de `develop` a `main` con tag semántico (`v0.X.0`), lo cual activa el CD (`cd.yml`) para publicar la imagen en Docker Hub y desplegar en AWS EC2.

## Secrets de GitHub Actions

Para la correcta ejecución de los flujos automatizados de CI y CD, se deben configurar los siguientes secretos en el repositorio:

| Secret | Flujo | Uso |
|---|---|---|
| `SONAR_TOKEN` | CI | Token de autenticación para el análisis de calidad con SonarCloud |
| `GEMINI_API_KEY` | CI | Llave de API para el agente de revisión de PRs Qodo AI |
| `DOCKERHUB_USERNAME` | CD | Nombre de usuario en Docker Hub para construir y publicar la imagen |
| `DOCKERHUB_TOKEN` | CD | Token de Docker Hub con permisos de escritura y lectura |
| `AWS_HOST` | CD | Host o dirección IP pública del servidor AWS EC2 de producción |
| `AWS_USER` | CD | Usuario SSH del servidor AWS (`ec2-user`) |
| `AWS_SSH_PRIVATE_KEY` | CD | Llave privada SSH (.pem) para autenticación sin contraseña |
| `AWS_SSH_PORT` | CD | *(Opcional)* Puerto SSH del servidor AWS (por defecto: `22`) |

## Créditos

Desarrollado para el curso **Desarrollo de Software III (Semestre 2026-1 / 2026-2)** — **Universidad del Valle, Escuela de Ingeniería de Sistemas y Computación (Célula 3)**:

- Daniel Andrade (`DAR`)
- Jhoan Fernández (`jsfv`)
- Juan Sebastián Sierra (`jss`)
- Nicolás Córdoba (`nco`)
- Juan AMpudia  (`maj`)
## Licencia

MIT — ver [`LICENSE`](LICENSE).
