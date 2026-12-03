# Radio Jugoseo — Usuarios y Roles

Microservicio Spring Boot 4.1.2, Java 17, JPA, MySQL y Spring Security. Gestiona registro de clientes, autenticación, renovación JWT y administración de cuentas. Puerto 8081, base `radiojugoseo_usuarios`.

## Instalación local

Ejecutar `database/schema.sql` en MySQL Workbench con una cuenta administradora para crear las tablas y los tres roles. El script no crea cuentas de aplicación ni usuarios MySQL. Configurar una cuenta MySQL local `jugoseo_app`@`127.0.0.1` con contraseña propia. Si existe, conservar su contraseña y otorgar permisos al esquema:

```sql
GRANT SELECT, INSERT, UPDATE, DELETE ON radiojugoseo_usuarios.* TO 'jugoseo_app'@'127.0.0.1';
```

No ejecutar scripts de inicialización destructivos sobre bases con datos. El backend no crea automáticamente las tablas (`ddl-auto=none`).

### Credenciales y ejecución

Configurar `DB_PASSWORD` y `JWT_SECRET`. La segunda es una clave aleatoria en Base64 con al menos 32 bytes decodificados, compartida por Usuarios, Programas y Tienda dentro de una misma instalación. Para generar una nueva clave local en PowerShell (solo si no existe una clave de esa instalación):

```powershell
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Contrasena MySQL' -AsSecureString)).Password
.\mvnw.cmd spring-boot:run
```

Para una instalación existente, cargar las credenciales locales ya configuradas. Los otros servicios deben recibir exactamente la misma clave JWT; no imprimirla, publicarla ni guardarla en Git. Puede utilizarse un almacén local cifrado o un gestor de secretos. El arranque de servicios usa sus propias variables de entorno por proceso.

### Primera cuenta administrativa (solo instalación nueva)

El SQL inicial no crea administradores. Registrar una cuenta propia de instalación como Cliente mediante el formulario o `POST /api/v1/auth/registro`; así la contraseña queda cifrada con BCrypt. Un administrador autorizado de la base local puede inicializar esa única cuenta con el rol Administrador y un correo interno `@jugoseo.com`. Verificar primero su identidad, que no exista otra cuenta con el correo interno y que la base sea la instalación nueva. No usar este procedimiento para modificar cuentas de una instalación existente. Después, cerrar la sesión inicial e iniciar sesión con el correo interno. Las siguientes cuentas internas se crean desde el panel administrativo.

Ejemplo de operación manual, con correos de ejemplo que deben sustituirse por la cuenta de instalación propia y su correo interno elegido (verificar que afecte exactamente una fila antes de confirmar):

```sql
USE radiojugoseo_usuarios;
START TRANSACTION;
UPDATE usuarios u JOIN roles r ON r.nombre = 'Administrador'
SET u.rol_id = r.id, u.correo = 'admin.instalacion@jugoseo.com',
    u.version_cuenta = u.version_cuenta + 1
WHERE u.correo = 'cuenta.instalacion@gmail.com' AND u.activo = TRUE
  AND u.rol_id = (SELECT id FROM roles WHERE nombre = 'Cliente');
SELECT ROW_COUNT() AS filas_actualizadas;
-- Ejecutar COMMIT solo tras verificar una fila; en otro caso ROLLBACK.
```

## API REST

Swagger UI: http://localhost:8081/swagger-ui/index.html. OpenAPI: http://localhost:8081/v3/api-docs.

- `POST /api/v1/auth/registro`: cliente nuevo; valida RUN, correo, contraseña y región/comuna.
- `POST /api/v1/auth/login` y `POST /api/v1/auth/renovar`: autenticación y renovación.
- `GET /api/v1/usuarios/me`: cuenta autenticada.
- `GET` y `POST /api/v1/usuarios`, `PUT` y `DELETE /api/v1/usuarios/{id}`: administración.

JWT HS256, emisor `radiojugoseo-usuarios`, tokens de acceso y renovación diferenciados, roles y versión de cuenta. El servicio comprueba el estado/versionado de la cuenta; los otros microservicios validan firma, emisor, vigencia y tipo de token, sin consultar inmediatamente la revocación de la cuenta.

## Pruebas

```powershell
.\mvnw.cmd clean verify
```

JUnit, Mockito, Spring Security Test, H2 en memoria y JaCoCo. La suite no necesita la base de datos de uso normal. Reportes `target/site/jacoco/index.html`, `jacoco.xml` y `target/surefire-reports`.

Última ejecución validada: 48 pruebas aprobadas en 8 clases; instrucciones 92,10 %, ramas 81,13 %, líneas 91,81 %, métodos 86,92 %. Pruebas de JWT, validación de formularios, servicios e integración HTTP.
