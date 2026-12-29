# inventory-backend

[![CI](https://github.com/SrNe0/inventory-backend/actions/workflows/ci.yml/badge.svg)](https://github.com/SrNe0/inventory-backend/actions/workflows/ci.yml)
![Java 25](https://img.shields.io/badge/Java-25-orange)
![Spring Boot 4.1](https://img.shields.io/badge/Spring%20Boot-4.1-6db33f)
![PostgreSQL 18](https://img.shields.io/badge/PostgreSQL-18-336791)

API REST de control de inventario. Es solo backend: el frontend es otro proyecto que consumirá esta API.

## Problema

Llevar el inventario a mano o en hojas de cálculo suele romperse cuando varias personas consultan y actualizan existencias al mismo tiempo: se pierde el rastro de quién modificó el stock, cuándo ocurrió cada entrada o salida, qué productos están por debajo del stock mínimo para reponer y por qué una diferencia de conteo físico no cuadra con el saldo registrado.

Inicié este repositorio en 2022 con un CRUD básico de categorías en Spring Boot 2.7 y MySQL. En 2026 decidí retomarlo y reconstruirlo desde cero sobre Java 25, Spring Boot 4.1 y PostgreSQL 18 para reflejar cómo diseño y entrego un servicio backend hoy. Ya tengo migraciones versionadas con Flyway y pruebas de integración contra una base de datos real; el resto (control de concurrencia en movimientos de stock, errores estandarizados con `ProblemDetail` (RFC 7807) y seguridad stateless con JWT) lo construyo por etapas, como se ve en el [roadmap](#roadmap).

El alcance se centra en la API como producto (categorías, productos con filtro de stock bajo y movimientos de inventario auditables e inmutables), dejando fuera de este repositorio el cliente frontend y módulos accesorios como gestión de proveedores o exportación de archivos.

## Demo

Todavía no está desplegada. La URL de la API, Swagger y las credenciales de demo llegan con la versión `v1.0.0`.

## Stack

| Pieza | Versión |
|---|---|
| Java | 25 (LTS) |
| Spring Boot | 4.1.2 |
| PostgreSQL | 18 |
| Flyway | gestionado por Spring Boot |
| Pruebas | JUnit, Testcontainers |
| Build | Maven 3.9.16 (vía `mvnw`) |
| CI | GitHub Actions |

Las versiones las gestiona el BOM de Spring Boot siempre que es posible.

## Arquitectura

Organizo el código **por funcionalidad** (*package-by-feature*), no por capa técnica. Esta es la estructura que sigo, y se irá llenando por etapas:

```
src/main/java/io/github/srne0/inventory/
├── category/    # entidad, repositorio, servicio, controlador, dto/
├── product/
├── movement/
├── user/
├── auth/        # login y emisión de JWT
└── common/      # errores (ProblemDetail), configuración, paginación
```

Hoy existen `InventoryApplication`, los paquetes `category` y `product` (entidad, repositorio, servicio, controlador y `dto/` cada uno) y `common` (errores con `ProblemDetail`, paginación y configuración de OpenAPI). La dependencia entre paquetes va en un solo sentido (`product` usa `category`; `category` solo declara el puerto `CategoryUsage`, que `product` implementa). El resto se agrega por etapas.

## Cómo correrlo

### Con Docker y Maven

Necesitas JDK 25 y Docker.

1. Copia las variables de ejemplo, cambia `DB_PASSWORD` y genera `JWT_SECRET` (la clave con la que se firman los tokens; sin ella la API no arranca):

   ```bash
   cp .env.example .env        # en Windows (cmd): copy .env.example .env
   openssl rand -base64 32     # copia el resultado en JWT_SECRET dentro de .env
   ```

2. Levanta PostgreSQL:

   ```bash
   docker compose up -d
   docker compose ps           # inventory-postgres debe quedar "healthy"
   ```

3. Arranca la API. Spring Boot **no lee `.env`**, solo Docker Compose lo lee, así que exporto las variables antes de ejecutar:

   ```bash
   set -a && . ./.env && set +a
   ./mvnw spring-boot:run
   ```

   Si no usas una terminal tipo bash, define `DB_URL`, `DB_USER`, `DB_PASSWORD` y `JWT_SECRET` en el entorno del proceso (por ejemplo, en la configuración de ejecución de tu IDE).

Si el puerto `5432` está ocupado, cambia `DB_PORT` y el puerto dentro de `DB_URL` (deben coincidir). Para cambiar el puerto de la API, define `SERVER_PORT`.

Para apagar la base de datos: `docker compose down` (con `-v` también borra los datos).

### Con Dev Container o GitHub Codespaces

Abre el repositorio en VS Code con la extensión Dev Containers y elige **Reopen in Container**, o crea un Codespace. El entorno trae Java 25 (Temurin) y docker-in-docker; crea `.env` si no existe y levanta PostgreSQL solo. Las variables `DB_*` ya vienen definidas en el contenedor.

### Variables de entorno

| Variable | Para qué sirve | Ejemplo |
|---|---|---|
| `DB_NAME` | Nombre de la base (Docker Compose) | `inventory` |
| `DB_USER` | Usuario de la base | `inventory` |
| `DB_PASSWORD` | Contraseña de la base (obligatoria) | `cambia-esta-clave` |
| `DB_PORT` | Puerto publicado por Docker Compose | `5432` |
| `DB_URL` | URL JDBC que usa la API | `jdbc:postgresql://localhost:5432/inventory` |
| `JWT_SECRET` | Clave de firma de los JWT: 256 bits en Base64, obligatoria (la API no arranca con una más corta de 32 bytes) | salida de `openssl rand -base64 32` |
| `JWT_EXPIRATION_MINUTES` | Minutos de validez del token (opcional) | `60` |
| `CORS_ALLOWED_ORIGINS` | Orígenes del navegador que pueden llamar a la API, separados por comas. Sin valor, no se permite ninguno | `http://localhost:3000,http://localhost:5173` |
| `INITIAL_ADMIN_USERNAME` / `INITIAL_ADMIN_PASSWORD` | Administrador que se crea al arrancar si no existe (contraseña de 12 caracteres o más) | `admin` / `una-clave-larga-1` |
| `INITIAL_OPERATOR_USERNAME` / `INITIAL_OPERATOR_PASSWORD` | Operador inicial (opcional), con las mismas reglas | `operador` / `otra-clave-larga-1` |

`.env` no se versiona. Ningún secreto vive en el repositorio.

## API y documentación

Con la aplicación en marcha (puerto `8080`, o el de `SERVER_PORT`):

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Especificación OpenAPI (JSON): `http://localhost:8080/v3/api-docs`

### Autenticación

Todas las rutas, salvo el login y la documentación, exigen un token en la cabecera `Authorization: Bearer <token>`. Sin token, o con uno caducado o alterado, responden `401`; con un token válido pero sin permiso para la operación, `403`. Ambos errores usan el mismo formato `ProblemDetail` que el resto de la API (el `401` lleva la cabecera `WWW-Authenticate: Bearer`, sin revelar el motivo concreto).

| Operación | `ADMIN` | `OPERATOR` |
|---|---|---|
| Consultar categorías y productos (`GET`) | ✅ | ✅ |
| Crear, editar y borrar categorías; crear, editar, dar de baja y reactivar productos | ✅ | `403` |
| Gestionar usuarios (todo, también consultar) | ✅ | `403` |

| Método | Ruta | Respuestas |
|---|---|---|
| `POST` | `/api/v1/auth/login` | `200` (token), `400`, `401` |

```bash
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"..."}'
# {"accessToken":"eyJ...","tokenType":"Bearer","expiresIn":3600}
```

- El token es un JWT firmado con HS256 que lleva el usuario (`sub`), su rol (`role`), el emisor (`iss`) y las fechas de emisión y caducidad. Va **firmado, no cifrado**: cualquiera puede leer su contenido, así que no lleva datos sensibles.
- Un usuario inexistente, una contraseña incorrecta y un usuario inactivo responden **lo mismo** (`401`), para no revelar qué usuarios existen.
- **Limitaciones conocidas:** no hay revocación, así que un token sigue valiendo hasta que caduca aunque se dé de baja al usuario; y el login no limita los intentos (se evaluará en la etapa de despliegue).
- **Limitación conocida:** Spring valida el cuerpo de la petición *antes* de comprobar el rol, así que un operador que envía un cuerpo inválido a una operación de escritura recibe `400` en lugar de `403`. La operación nunca se ejecuta; solo ve los errores de validación de esa ruta.
- Todavía no se crean usuarios iniciales: llegan con la gestión de usuarios y el arranque de la demo, dentro de esta misma etapa.

### Usuarios iniciales

La API no tiene registro público, así que el primer `ADMIN` nace al arrancar a partir de variables de entorno (`INITIAL_ADMIN_USERNAME` e `INITIAL_ADMIN_PASSWORD`). Ni las contraseñas ni sus hashes están en el repositorio.

- Es **crear si no existe**: si el usuario ya existe, no se toca (ni contraseña, ni rol, ni estado). Por eso reiniciar es seguro, no pisa una contraseña cambiada y, con el primer `ADMIN` creado, puedes quitar las variables.
- Cada par se define completo o no se define; una contraseña débil o un usuario con formato inválido impiden el arranque.
- Si no existe ningún `ADMIN` activo y no hay variables, la aplicación arranca y deja un aviso en el log: nadie podrá entrar como administrador hasta que exista uno.
- El `OPERATOR` inicial es opcional. La unicidad la garantiza el índice único de la base de datos, así que varias réplicas arrancando a la vez no duplican usuarios.

### Swagger con autenticación

En Swagger UI, haz `POST /api/v1/auth/login`, copia el `accessToken` de la respuesta, pulsa **Authorize** (arriba a la derecha) y pégalo sin el prefijo `Bearer `. Desde ese momento todas las llamadas desde Swagger llevan el token. El login no lo necesita. El token no se guarda en el navegador: al recargar la página hay que pegarlo de nuevo.

### CORS

CORS **no protege la API**: es una política del navegador que decide si el JavaScript de un sitio puede leer las respuestas de otro origen. Un `curl` o un script la ignoran, y la API sigue protegida únicamente por el token. Lo que evita es que una página ajena lea datos en el navegador de una persona autenticada.

- `CORS_ALLOWED_ORIGINS` lista los orígenes exactos que pueden llamar a la API desde un navegador (por ejemplo, `https://app.ejemplo.com`). **Sin valor, no se permite ninguno.** La aplicación no arranca si la lista contiene un comodín (`*`), un origen mal formado o uno con barra final o ruta (el navegador nunca los envía así y no coincidirían).
- Solo aplica a `/api/**`. Métodos `GET`, `POST`, `PUT`, `DELETE` y `OPTIONS`; cabeceras `Authorization`, `Content-Type` y `Accept`; sin credenciales (el token va en una cabecera, no en una cookie).
- Se expone la cabecera `Location`: sin ella, el navegador la ocultaría al frontend y no podría leer la URL de un recurso recién creado.
- La petición previa del navegador (`OPTIONS`, que se envía **sin token**) se atiende antes de comprobar la autenticación, y los `401` también llevan las cabeceras CORS para que el frontend pueda leer que su token caducó.

### Usuarios

Solo para administradores. No hay registro público: los usuarios los crea un `ADMIN`.

| Método | Ruta | Respuestas |
|---|---|---|
| `POST` | `/api/v1/users` | `201` (con `Location`), `400`, `409` |
| `GET` | `/api/v1/users` | `200`, `400` |
| `GET` | `/api/v1/users/{id}` | `200`, `404` |
| `DELETE` | `/api/v1/users/{id}` | `204` (baja lógica, idempotente), `404`, `409` |
| `POST` | `/api/v1/users/{id}/reactivate` | `200`, `404` |

- El nombre de usuario tiene de 3 a 50 caracteres (letras, números, punto, guion y guion bajo) y es único sin distinguir mayúsculas. La contraseña, de al menos 12 caracteres y como máximo 72 bytes en UTF-8; si no cumple, el error sale por campo.
- **La contraseña y su hash no salen nunca** en ninguna respuesta, y el listado no permite ordenar por ellos (ordenar por un campo oculto filtraría información sobre su valor).
- **No se puede dar de baja al último administrador activo** (`409`), ni uno mismo: nadie podría volver a gestionar los usuarios. La regla es segura frente a bajas simultáneas.
- **Limitaciones conocidas:** de momento no se puede cambiar el rol ni la contraseña de un usuario; y quien es dado de baja conserva su token hasta que caduca (60 minutos por defecto).

### Categorías

Categorías, en `/api/v1/categories`:

| Método | Ruta | Respuestas |
|---|---|---|
| `POST` | `/api/v1/categories` | `201` (con `Location`), `400`, `409` |
| `GET` | `/api/v1/categories` | `200`, `400` |
| `GET` | `/api/v1/categories/{id}` | `200`, `400`, `404` |
| `PUT` | `/api/v1/categories/{id}` | `200`, `400`, `404`, `409` |
| `DELETE` | `/api/v1/categories/{id}` | `204`, `404`, `409` (tiene productos, incluidos los dados de baja) |

El listado devuelve un `PagedModel` (`content` y `page`). El tamaño por defecto es 20 y el máximo 100: un `size` mayor se recorta en silencio, así que conviene leer siempre `page.totalElements`. Se puede ordenar con `sort` por `id`, `name`, `createdAt` o `updatedAt` (por defecto `name` ascendente). Los errores usan `application/problem+json` (RFC 9457) y las validaciones añaden `errors` con el campo y el mensaje.

### Productos

| Método | Ruta | Respuestas |
|---|---|---|
| `POST` | `/api/v1/products` | `201` (con `Location`), `400`, `409`, `422` |
| `GET` | `/api/v1/products` | `200`, `400` |
| `GET` | `/api/v1/products/{id}` | `200`, `400`, `404` |
| `PUT` | `/api/v1/products/{id}` | `200`, `400`, `404`, `409`, `422` |
| `DELETE` | `/api/v1/products/{id}` | `204`, `400`, `404` (baja lógica, idempotente) |
| `POST` | `/api/v1/products/{id}/reactivate` | `200`, `400`, `404` |

- El listado admite filtros opcionales que se combinan: `name` (texto contenido, sin distinguir mayúsculas), `categoryId`, `active` (sin valor devuelve también las bajas) y `lowStock=true` (`stock` menor o igual a `minStock`). Se puede ordenar por `id`, `sku`, `name`, `price`, `createdAt` o `updatedAt`.
- El **SKU** se normaliza (sin espacios y en mayúsculas), es único y no se puede cambiar. El SKU de un producto dado de baja sigue ocupado: el `409` indica cómo reactivarlo.
- El **stock** se fija al crear. El `PUT` no lo modifica (si se envía, se ignora): cuando existan los movimientos de inventario serán la única forma de cambiarlo.
- El **precio** admite como máximo 10 dígitos enteros y 2 decimales; con más decimales responde `400` en lugar de redondear.
- El `PUT` exige la **`version`** que el cliente leyó. Si otra persona modificó el producto entretanto responde `409`: hay que consultarlo de nuevo y reaplicar los cambios.
- Una categoría inexistente en el cuerpo responde `422` (no `404`: la URL sí existe).

## Pruebas

```bash
./mvnw verify
```

Necesita Docker en marcha: las pruebas de repositorio, de contexto y del contrato OpenAPI levantan un PostgreSQL 18 real con Testcontainers y aplican las migraciones de Flyway. El controlador se prueba con `@WebMvcTest` y el servicio con Mockito, sin base de datos. No necesita variables de entorno. La misma verificación corre en CI en cada pull request.

## Decisiones técnicas

- **Flyway con `ddl-auto: validate` en lugar de `update`**: delego todos los cambios de esquema a scripts SQL versionados en Flyway y dejo a Hibernate únicamente validando que las entidades coincidan al arrancar. Si falta una migración o una columna no cuadra, la aplicación falla de inmediato antes de recibir tráfico.
- **Testcontainers con PostgreSQL 18 real en lugar de H2**: ejecuto las pruebas de integración contra el mismo motor de base de datos que corre en producción usando `@ServiceConnection`. Así evito falsos positivos por diferencias de dialecto SQL, tipos de datos o restricciones (`CHECK`) y el CI no necesita secretos de base de datos.
- **Configuración por variables de entorno sin contraseñas por defecto (*fail-fast*)**: ni `application.yaml` ni `compose.yaml` incluyen contraseñas por defecto. Si falta `DB_PASSWORD`, tanto Docker Compose como Spring Boot abortan el arranque de forma explícita en vez de iniciar con credenciales inseguras.
- **`open-in-view: false`**: desactivo *Open Session in View* para que la sesión de JPA y la conexión a la base de datos se cierren al terminar la transacción en la capa de servicio, evitando retener conexiones durante la serialización JSON. Una carga perezosa fuera de la transacción falla de forma explícita (`LazyInitializationException`) en vez de ejecutar consultas SQL ocultas.
- **Dev Container con Temurin 25, `docker-in-docker` y `remoteEnv`**: uso la imagen base de Debian con la feature de Java configurada en Temurin (`jdkDistro: tem`) para igualar el JDK del CI, e inyecto las variables de ejemplo mediante `remoteEnv` en lugar de `spring.config.import: optional:file:.env` para no acoplar la configuración de producción a archivos locales.
- **JWT stateless con el Resource Server nativo de Spring Security (HS256)**: la API no guarda sesión, valida la firma en cada petición y fija el algoritmo en el servidor, de modo que un token que declare otro (HS384, `none`) se rechaza. El secreto sale de una variable de entorno y la aplicación no arranca si mide menos de 256 bits. Asumo una ventana de validez sin revocación a cambio de no consultar la base de datos en cada petición.
- **Roles con anotaciones propias (`@AdminOnly`, `@AnyRole`) y una prueba guardiana**: cada endpoint declara quién puede usarlo y esa misma anotación documenta los `401` y `403` en OpenAPI. Como `anyRequest().authenticated()` dejaría abierto a cualquier usuario autenticado un endpoint al que se le olvide la anotación, una prueba recorre todos los endpoints registrados y falla si alguno no declara su regla; otra prueba (endpoint × rol) comprueba que las reglas se cumplen.
- **Errores de seguridad con el mismo formato que el resto**: los `401` y `403` se producen en los filtros, antes de llegar a un controlador, así que `SecurityProblemHandler` delega en el mecanismo de MVC y el `ProblemDetail` lo sigue generando un único `@RestControllerAdvice`. El Resource Server tiene sus propios manejadores y hay que configurarlos aparte.
- **Usuarios iniciales desde variables de entorno, solo "crear si no existe"**: evita contraseñas o hashes en el repositorio y que un reinicio pise una contraseña cambiada. La idempotencia no la da la comprobación previa (dos réplicas pueden leer "no existe" a la vez), sino el índice único; por eso el guardado captura la violación y la trata como "ya existía".
- **CORS por entorno, con orígenes exactos y validados al arrancar**: la lista sale de una variable de entorno y no hay valor por defecto, de modo que sin configurar nada no se permite ningún origen. Rechazo los comodines y los orígenes con barra final porque son errores silenciosos (un comodín abre la API a cualquier sitio web; una barra final hace que el origen nunca coincida y el frontend falle sin explicación). Expongo `Location` para que el navegador permita leerla.
- **Bloqueo pesimista para el último administrador (*write skew*)**: si dos administradores se dan de baja a la vez, cada transacción ve "quedan dos", comprueba que sobra uno y actualiza una fila distinta; las dos confirman y no queda nadie. `@Version` no sirve (son filas distintas) y la base no puede expresarlo como restricción, así que la baja bloquea con `SELECT ... FOR UPDATE`, ordenado por `id` para evitar *deadlocks*, el conjunto de administradores activos antes de decidir. Una prueba repite la carrera 30 veces y, sin el bloqueo, falla en la primera.
- **Contraseñas con BCrypt y política en bytes**: BCrypt solo usa los primeros 72 bytes, así que el máximo se mide en bytes UTF-8 y no en caracteres; el mínimo es de 12.
- **Rama `main` protegida y flujo por PR**: todo cambio entra por pull request con el job `build` (`./mvnw -B verify`) en verde y la rama actualizada respecto a `main`.

## Roadmap

| Etapa | Versión | Contenido | Estado |
|---|---|---|---|
| 0. Base limpia | `v0.1.0` | Java 25 + Spring Boot 4.1, PostgreSQL + Flyway, CI, Dev Container, documentación | ✅ |
| 1. Categorías y cimientos de la API | `v0.2.0` | CRUD, DTOs, validación, `ProblemDetail`, paginación, OpenAPI | ✅ |
| 2. Productos | `v0.3.0` | SKU único, baja lógica, filtros, bloqueo optimista | ✅ |
| 3. Seguridad | `v0.4.0` | Usuarios, JWT, roles `ADMIN`/`OPERATOR`, CORS, usuarios iniciales | ✅ |
| 4. Movimientos de inventario | `v0.5.0` | Entradas, salidas y ajustes inmutables, concurrencia | ⏳ |
| 5. Contenedores y CI/CD | `v0.6.0` | Docker, Actuator, imagen en GHCR, Caddy | ⏳ |
| 6. Despliegue y demo | `v1.0.0` | Despliegue público, perfil demo, README final | ⏳ |

✅ terminada · 🚧 en curso · ⏳ pendiente

## Licencia

[MIT](LICENSE)
