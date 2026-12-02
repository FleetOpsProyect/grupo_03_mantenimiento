# Pruebas de seguridad - MS Mantenimiento (Grupo 03)

Análisis del microservicio con dos enfoques:

- **OWASP ZAP**: análisis basado en reglas (imagen `ghcr.io/zaproxy/zaproxy:stable`).
- **Strix**: pruebas de intrusión con agentes de IA.

Antes de ejecutar cualquier herramienta, lea el alcance en [scope.md](scope.md).

## Actualizar el paquete nginx en la EC2 (sin cambio de código) `2a8bb94`: `server_tokens off` en `deploy/nginx/security.conf` `2a8bb94`: `Strict-Transport-Security` en `deploy/nginx/security.conf` `2a8bb94`: `SecurityHeadersFilter` `2a8bb94`: `SecurityHeadersFilter` (`same-origin`) `2a8bb94`: `SecurityHeadersFilter` (`Cache-Control: no-store` por defecto) | Corregido | || Corregido | || Corregido | || Corregido en el repositorio; pendiente de aplicar en la EC2 | || Corregido en el repositorio; pendiente de aplicar en la EC2 | || Pendiente: se aplica en la EC2 | |Estructura

| Ruta | Contenido |
|------|-----------|
| `scope.md` | Alcance: objetivos, puertos, endpoints, datos de prueba y restricciones de AWS |
| `zap/zap-api.conf` | Configuración de reglas de ZAP (se genera en la primera ejecución con `-g`) |
| `zap/reports/` | Reportes HTML y JSON de cada ejecución de ZAP |
| `strix/instructions.md` | Archivo de instrucciones con el alcance para Strix (`--instruction-file`) |
| `strix/reports/` | Copia de los reportes de Strix (la salida cruda en `strix_runs/` no se versiona) |

## 1. Preparación

1. Hacer commit de todos los cambios. Strix monta el directorio analizado con permisos de escritura.
2. Levantar el entorno local con una base de datos PostgreSQL local (nunca la de producción) y
   comprobar que `http://localhost:8083/v3/api-docs` responde.
3. Verificar que Docker esté en ejecución.

## 2. ZAP

Los comandos se ejecutan desde la raíz del repositorio en PowerShell.

### 2.1 Modo seguro contra la EC2 (solo pasivo)

`-S` omite el escaneo activo y ejecuta solo el análisis pasivo.

```powershell
docker run --rm -v "${PWD}/security/zap:/zap/wrk/:rw" -t ghcr.io/zaproxy/zaproxy:stable `
  zap-api-scan.py -t https://fleetops-mantenimiento.duckdns.org:6767/v3/api-docs -f openapi -S `
  -g zap-api.conf -r reports/run1-ec2-safe.html -J reports/run1-ec2-safe.json
```

`-g zap-api.conf` genera la configuración de reglas por defecto. En las siguientes ejecuciones se
usa `-c zap-api.conf` para marcar reglas como `IGNORE`, `WARN` o `FAIL`.

### 2.2 Escaneo activo contra el entorno local (opcional)

Solo contra `localhost`. Sin `-S`, ZAP envía payloads de ataque y crea datos en la base de datos local.

```powershell
docker run --rm -v "${PWD}/security/zap:/zap/wrk/:rw" -t ghcr.io/zaproxy/zaproxy:stable `
  zap-api-scan.py -t http://host.docker.internal:8083/v3/api-docs -f openapi `
  -c zap-api.conf -r reports/run1-local-active.html -J reports/run1-local-active.json
```

## 3. Strix

Solo contra el entorno local y el código fuente (ver `scope.md`, sección 3). Se ejecuta en Ubuntu
(WSL) con la integración de Docker Desktop activada para la distribución.

```bash
curl -sSL https://strix.ai/install | bash   # instalación, una sola vez
source ~/.bashrc

export STRIX_LLM="gemini/gemini-3.5-flash-lite"
read -s LLM_API_KEY                          # la clave se pega sin mostrarse ni quedar en el historial
export LLM_API_KEY
export GEMINI_API_KEY="$LLM_API_KEY"

strix -n -t ./ -t http://host.docker.internal:8083 --scan-mode quick --max-budget 2 \
  --instruction-file security/strix/instructions.md
```

- `--scan-mode quick`: el modo por defecto es `deep`, mucho más costoso.
- `--max-budget 2`: límite de gasto del LLM en USD para todos los agentes.
- Al terminar, revisar `git status`, revertir cualquier archivo modificado por Strix y copiar el
  reporte de `strix_runs/<run>` a `security/strix/reports/`.

## 4. Hallazgos

| ID | Hallazgo | Microservicio | Detectado por (ZAP / Strix / ambos) | Severidad | ¿Reproducido? (evidencia) | Corrección aplicada (commit) | Estado (corregido / pendiente / falso positivo) | Resultado de la segunda ejecución |
|----|----------|---------------|-------------------------------------|-----------|---------------------------|------------------------------|-------------------------------------------------|-----------------------------------|
| 1 | nginx 1.30.6 con vulnerabilidades conocidas (3 altas, 4 medias, 2 bajas según la base de ZAP) | Mantenimiento (proxy nginx de la EC2) | ZAP | Alta | Sí: `curl -D - https://fleetops-mantenimiento.duckdns.org:6767/v3/api-docs` devuelve `Server: nginx/1.30.6` | Actualizar el paquete nginx en la EC2 (sin cambio de código) | Pendiente: se aplica en la EC2 | |
| 2 | El header `Server` revela la versión de nginx | Mantenimiento (proxy nginx de la EC2) | ZAP | Baja | Sí: mismo `curl` que el ID 1 | `2a8bb94`: `server_tokens off` en `deploy/nginx/security.conf` | Corregido en el repositorio; pendiente de aplicar en la EC2 | |
| 3 | Falta `Strict-Transport-Security` (HSTS) | Mantenimiento (proxy nginx de la EC2) | ZAP | Baja | Sí: el header no aparece en la respuesta HTTPS | `2a8bb94`: `Strict-Transport-Security` en `deploy/nginx/security.conf` | Corregido en el repositorio; pendiente de aplicar en la EC2 | |
| 4 | Falta `X-Content-Type-Options: nosniff` | Mantenimiento | ZAP | Baja | Sí: el header no aparece en la respuesta | `2a8bb94`: `SecurityHeadersFilter` | Corregido | |
| 5 | Falta `Cross-Origin-Resource-Policy` | Mantenimiento | ZAP | Baja | Sí: el header no aparece en la respuesta | `2a8bb94`: `SecurityHeadersFilter` (`same-origin`) | Corregido | |
| 6 | `/v3/api-docs` sin `Cache-Control` explícito | Mantenimiento | ZAP | Informativa | Sí | `2a8bb94`: `SecurityHeadersFilter` (`Cache-Control: no-store` por defecto) | Corregido | |
| 7 | Content-Type inesperado (`text/html`) en `/swagger-ui/index.html` y en la página 404 de la raíz | Mantenimiento | ZAP | Baja | Sí | No aplica | Falso positivo: Swagger UI es HTML por diseño | |
| 8 | Respuestas 4xx en los endpoints | Mantenimiento | ZAP | Informativa | Sí: ZAP envía el texto `id` como UUID y el servicio responde 400 | No aplica | Falso positivo: es la validación esperada | |
| 9 | User Agent Fuzzer | Mantenimiento | ZAP | Informativa | Sí | No aplica | Falso positivo: el servicio responde igual a todos los User-Agent | |

## 5. Ejecuciones

| Ejecución | Fecha | Herramienta | Objetivo | Modo | Reporte |
|-----------|-------|-------------|----------|------|---------|
| 1 | | ZAP | EC2 | Seguro (`-S`) | `zap/reports/run1-ec2-safe.html` |
| 1 | 2026-12-02 | Strix | Local + código | quick | `strix/reports/run1-quota-exceeded/` (abortada, ver 5.1) |
| 2 | | ZAP | EC2 | Seguro (`-S`) | |
| 2 | | Strix | Local + código | quick | |

Si la cuota del LLM se agota, se documenta aquí el modelo, el error y el alcance que se alcanzó a analizar.

### 5.1 Strix, ejecución 1: cuota del LLM agotada

| Campo | Valor |
|-------|-------|
| Fecha y duración | 2026-12-02, de 17:36 a 17:44 (unos 8 minutos) |
| Modelo | `gemini/gemini-3.5-flash-lite` (Google AI Studio, capa gratuita) |
| Comando | `strix -n -t ./ -t http://host.docker.internal:8083 --scan-mode quick --max-budget 2 --instruction-file security/strix/instructions.md` |
| Error | `429 RESOURCE_EXHAUSTED`: "Generate content input tokens per minute limit exceeded on Free Tier" (`GenerateContentInputTokensPerModelPerMinute-FreeTier`, límite de 250.000 tokens de entrada por minuto) |
| Consumo | 5,9 M tokens de entrada (5,3 M en caché), 7,4 K tokens de salida. Costo estimado por Strix: USD 0,3561 (no facturado, capa gratuita) |
| Resultado | Tres agentes fallaron por el límite de cuota y Strix abortó el escaneo con 0 vulnerabilidades reportadas |
| Alcance analizado | Parcial: el reconocimiento inicial del código y de la API local, sin hallazgos confirmados |

Causa: cada agente envía al modelo el contexto completo (código, instrucciones e historial) en cada
turno, y Strix ejecuta varios agentes en paralelo. El consumo, de unos 700.000 tokens por minuto, supera
casi tres veces el límite de la capa gratuita.

Siguiente paso: repetir la ejecución con un proyecto con facturación activa (límites mayores) o con otro
proveedor, manteniendo `--max-budget 2` como tope de gasto.

## 6. Conclusión

Pendiente: qué detectó cada herramienta, en qué coincidieron, qué se corrigió y qué quedó pendiente,
con su justificación.
