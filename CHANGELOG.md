# Changelog

Todos los cambios relevantes de este proyecto se documentan en este archivo.

El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y el proyecto usa [Versionado Semántico](https://semver.org/lang/es/).

## [Unreleased]

### Added
- Tabla `stock_movement` (migración `V5__movimientos.sql`): libro mayor de movimientos de inventario (`ENTRY`, `EXIT`, `ADJUSTMENT`) con `previous_stock`, `new_stock` y `created_by`. La base de datos impone la aritmética de cada tipo, exige motivo en los ajustes y rechaza `UPDATE` y `DELETE` con un trigger. La entidad `StockMovement` es inmutable.

## [0.4.0] - 2026-12-29

### Added
- Tabla `app_user` (migración `V4__usuarios.sql`) con nombre de usuario único sin distinguir mayúsculas, hash de contraseña, rol (`ADMIN` u `OPERATOR`, con `CHECK`) y estado.
- Inicio de sesión: `POST /api/v1/auth/login` emite un JWT firmado con HS256. La API valida el token con el Resource Server de Spring Security, con el algoritmo fijado en el servidor, y exige autenticación en todas las rutas salvo el login y la documentación.
- Configuración `JWT_SECRET` (Base64, mínimo 256 bits, obligatoria) y `JWT_EXPIRATION_MINUTES` (60 por defecto).
- Cifrado de contraseñas con BCrypt (`spring-security-crypto`) y política de contraseñas: mínimo 12 caracteres y máximo 72 bytes en UTF-8, el límite real de BCrypt.
- Roles `ADMIN` y `OPERATOR` aplicados con `@AdminOnly` y `@AnyRole`: cualquier usuario autenticado consulta; solo `ADMIN` crea, edita, borra, da de baja o reactiva categorías y productos.
- Los errores `401` y `403` responden con `ProblemDetail`, también cuando los produce un filtro de seguridad, y están documentados en OpenAPI.
- Prueba guardiana que exige que todo endpoint nuevo declare su regla de acceso, y matriz endpoint × rol.
- Gestión de usuarios para administradores en `/api/v1/users`: alta, listado paginado, consulta, baja lógica idempotente y reactivación. No hay registro público.
- Restricción `@ValidPassword`: los errores de la política de contraseñas salen por campo, como el resto de validaciones.
- Regla del último administrador: no se puede dar de baja al último `ADMIN` activo (`409`), con bloqueo pesimista que la hace segura frente a bajas simultáneas.
- CORS configurable por entorno con `CORS_ALLOWED_ORIGINS`: orígenes exactos validados al arrancar (sin comodines), sin ninguno por defecto, solo para `/api/**` y con la cabecera `Location` expuesta.
- Swagger UI con el botón **Authorize**: esquema `bearerAuth` (JWT) global, con el login excluido.
- Usuarios iniciales (`ADMIN` y `OPERATOR` opcional) creados al arrancar desde `INITIAL_*`, sin contraseñas en el repositorio: solo se crean si no existen y nunca se modifica un usuario existente.

### Fixed
- Los fallos de concurrencia de la base de datos (por ejemplo, un *deadlock*) responden `409` con un mensaje genérico en lugar de `500`; el bloqueo optimista de productos conserva su mensaje específico.

## [0.3.0] - 2026-12-04

### Added
- Tabla `product` (migración `V3__productos.sql`) con SKU único, precio `NUMERIC(12,2)`, `CHECK`s, clave foránea con `ON DELETE RESTRICT` y control de versión.
- CRUD de productos en `/api/v1/products` con baja lógica idempotente, reactivación (`POST /{id}/reactivate`) y listado paginado y ordenable.
- Filtros del listado de productos (`name`, `categoryId`, `active`, `lowStock`) con `Specification`.
- Bloqueo optimista expuesto en la API: el `PUT` exige la `version` leída y responde `409` si está desfasada.
- Respuesta `422` para referencias a recursos inexistentes dentro del cuerpo (por ejemplo, una categoría que no existe).
- Meta-anotaciones de OpenAPI (`@ApiBadRequest`, `@ApiNotFound`, `@ApiConflict`, `@ApiUnprocessable`) para documentar los errores sin repetir código.

### Changed
- Borrar una categoría con productos (también dados de baja) responde `409` indicando cuántos son.
- Los controladores comparten el desempate por `id` del orden de los listados.

## [0.2.0] - 2026-11-07

### Added
- CRUD de categorías en `/api/v1/categories` (`POST`, `GET`, `PUT`, `DELETE`) con DTOs, validación y recorte de espacios.
- Migración `V2__categorias.sql`: tabla `category` con nombre único sin distinguir mayúsculas.
- Errores estandarizados con `ProblemDetail` (RFC 9457): `400` con errores por campo, `404` y `409`.
- Listado de categorías paginado y ordenable (`PagedModel`; tamaño 20 por defecto y 100 como máximo; orden validado con lista blanca).
- Documentación OpenAPI y Swagger UI con springdoc (`/v3/api-docs`, `/swagger-ui.html`).
- Pruebas en tres capas: unitarias (Mockito), de slice (`@WebMvcTest`, `@DataJpaTest`) y de integración con PostgreSQL real, además de una prueba de concurrencia y otra del contrato OpenAPI.

### Changed
- El orden del listado añade `id` como último criterio para que la paginación no repita ni salte filas cuando hay empates.

## [0.1.0] - 2026-10-27

### Added
- Flyway para las migraciones del esquema, con la migración inicial `V1__esquema_inicial.sql`.
- PostgreSQL 18 como base de datos, con `compose.yaml` para desarrollo local y `.env.example` con las variables de entorno.
- Prueba de contexto con Testcontainers y PostgreSQL (`@ServiceConnection`).
- Workflow de integración continua con GitHub Actions (`build`: JDK 25, `./mvnw -B verify`).
- Dev Container con Java 25, PostgreSQL y docker-in-docker, compatible con VS Code y GitHub Codespaces.
- `README.md`, `CHANGELOG.md` y licencia MIT.

### Changed
- Migración a Java 25 y Spring Boot 4.1.2.
- El paquete base pasa de `com.company.inventory` a `io.github.srne0.inventory`.
- Maven Wrapper actualizado a Maven 3.9.16 en modo *only-script* (sin `maven-wrapper.jar` versionado).
- Fines de línea normalizados con `.gitattributes` y `.gitignore` actualizado.
- La configuración de la base de datos se lee solo desde variables de entorno.

### Removed
- Conector de MySQL.
- Ramas `develop` y `feature/category`.

[Unreleased]: https://github.com/SrNe0/inventory-backend/compare/v0.4.0...HEAD
[0.4.0]: https://github.com/SrNe0/inventory-backend/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/SrNe0/inventory-backend/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/SrNe0/inventory-backend/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/SrNe0/inventory-backend/releases/tag/v0.1.0
