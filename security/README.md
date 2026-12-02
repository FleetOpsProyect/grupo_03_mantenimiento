# Pruebas de seguridad - MS Mantenimiento (Grupo 03)

Análisis del microservicio con dos enfoques:

- **OWASP ZAP**: análisis basado en reglas (imagen `ghcr.io/zaproxy/zaproxy:stable`).
- **Strix**: pruebas de intrusión con agentes de IA.

Antes de ejecutar cualquier herramienta, lea el alcance en [scope.md](scope.md).

## Estructura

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

Solo contra el entorno local y el código fuente (ver `scope.md`, sección 3).

```powershell
$env:STRIX_LLM = "<proveedor/modelo>"
$env:LLM_API_KEY = "<api-key>"   # solo en la sesión de la terminal, nunca en archivos

strix -n -t ./ -t http://host.docker.internal:8083 --scan-mode quick --max-budget 2 `
  --instruction-file security/strix/instructions.md
```

- `--scan-mode quick`: el modo por defecto es `deep`, mucho más costoso.
- `--max-budget 2`: límite de gasto del LLM en USD para todos los agentes.
- Al terminar, revisar `git status`, revertir cualquier archivo modificado por Strix y copiar el
  reporte de `strix_runs/<run>` a `security/strix/reports/`.

## 4. Hallazgos

| ID | Hallazgo | Microservicio | Detectado por (ZAP / Strix / ambos) | Severidad | ¿Reproducido? (evidencia) | Corrección aplicada (commit) | Estado (corregido / pendiente / falso positivo) | Resultado de la segunda ejecución |
|----|----------|---------------|-------------------------------------|-----------|---------------------------|------------------------------|-------------------------------------------------|-----------------------------------|
| 1 | | Mantenimiento | | | | | | |
| 2 | | Mantenimiento | | | | | | |

## 5. Ejecuciones

| Ejecución | Fecha | Herramienta | Objetivo | Modo | Reporte |
|-----------|-------|-------------|----------|------|---------|
| 1 | | ZAP | EC2 | Seguro (`-S`) | `zap/reports/run1-ec2-safe.html` |
| 1 | | Strix | Local + código | quick | `strix/reports/` |
| 2 | | ZAP | EC2 | Seguro (`-S`) | |
| 2 | | Strix | Local + código | quick | |

Si la cuota del LLM se agota, se documenta aquí el modelo, el error y el alcance que se alcanzó a analizar.

## 6. Conclusión

Pendiente: qué detectó cada herramienta, en qué coincidieron, qué se corrigió y qué quedó pendiente,
con su justificación.
