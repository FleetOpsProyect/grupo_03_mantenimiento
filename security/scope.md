# Alcance de las pruebas de seguridad - MS Mantenimiento (Grupo 03)

Este documento define qué se puede probar, desde dónde y con qué datos. Cualquier prueba fuera de
este alcance está prohibida. Política de referencia:
<https://aws.amazon.com/es/security/penetration-testing/>

## 1. Objetivos autorizados

| ID | Entorno | Objetivo | Puerto | Herramientas permitidas |
|----|---------|----------|--------|-------------------------|
| A1 | Local (Docker en la máquina del equipo) | `http://localhost:8083` | 8083 | ZAP (pasivo y activo), Strix |
| A2 | AWS EC2 del equipo (us-east-2) | `https://fleetops-mantenimiento.duckdns.org:6767` | 6767 | Solo ZAP en modo seguro (`zap-api-scan.py -S`) |
| A3 | Código fuente | Este repositorio (`./`) | - | Strix (análisis estático y dinámico local) |

El dominio de DuckDNS apunta a la IP pública de la instancia del equipo. Si la IP cambia, se
verifica el registro antes de la prueba. Servicio AWS involucrado: **Amazon EC2**, que está en la lista de servicios
permitidos sin aprobación previa.

### Endpoints dentro del alcance

| Método | Ruta | Descripción |
|--------|------|-------------|
| POST | `/maintenance` | Registrar orden manual (HU-03) |
| PUT | `/maintenance/{id}/status` | Iniciar o completar una orden (HU-08) |
| PUT | `/maintenance/{id}/technician` | Asignar técnico (HU-08) |
| POST | `/maintenance/rules` | Registrar regla de mantenimiento preventivo |
| GET | `/v3/api-docs`, `/swagger-ui/**` | Documentación OpenAPI |

## 2. Fuera del alcance

- El puerto de Actuator (`18001`) en la EC2. Está restringido por Security Group a la IP de monitoreo.
- La base de datos administrada (Supabase) y cualquier base de datos que no sea la local de prueba.
- Los tópicos SNS y las colas SQS (propias y de otros equipos).
- Los microservicios de otros equipos (Vehículos, Incidentes, etc.) y el API Gateway compartido.
- Loki, Alloy, Grafana y Prometheus.
- Cualquier otra IP, dominio, subdominio o cuenta de AWS.

## 3. Restricciones (obligatorias)

- Prohibida la denegación de servicio (DoS/DDoS), incluso simulada.
- Prohibida la inundación de peticiones y la fuerza bruta. Límite: **60 peticiones por minuto** contra
  la EC2; contra el entorno local, sin ráfagas que degraden el servicio.
- Prohibido el escaneo activo (ZAP sin `-S`) y el uso de Strix contra la EC2. Strix no ofrece un
  límite explícito de peticiones por segundo, por lo que solo se ejecuta contra el entorno local (A1, A3).
- Prohibido el secuestro de buckets S3 y subdominios, el secuestro o pharming de DNS y la enumeración
  de zonas en Route 53.
- No se usa API Gateway ni Bedrock AgentCore como origen de pruebas.
- No se realizan pruebas de Command and Control (C2).
- Cada ejecución se supervisa y se detiene si afecta el servicio o sale del alcance.
- Las vulnerabilidades en herramientas o servicios de AWS se reportan a AWS Security dentro de las
  24 horas siguientes al final de la prueba.

## 4. Datos de prueba

- Solo datos ficticios: UUIDs generados para vehículos, técnicos e incidentes, y descripciones de prueba.
- El entorno local usa una base de datos PostgreSQL local, nunca la base de datos de producción.
- No se incluyen secretos, credenciales ni API keys en el código, en las instrucciones ni en los reportes.
- La API key del LLM de Strix se pasa solo como variable de entorno (`LLM_API_KEY`).

## 5. Ventana y responsables

| Campo | Valor |
|-------|-------|
| Fecha de ejecución | 2026-12-02 |
| Responsable | `<nombre>` |
| Modelo LLM usado por Strix | `gemini/gemini-3.5-flash-lite` (Google AI Studio) |
| ¿Capa gratuita del LLM? | Sí (el proveedor puede usar el código enviado) |
