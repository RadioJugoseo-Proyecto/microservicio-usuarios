package cl.radiojugoseo.usuariosroles.service;

import cl.radiojugoseo.usuariosroles.config.JwtConfig;
import cl.radiojugoseo.usuariosroles.entity.Usuario;
import cl.radiojugoseo.usuariosroles.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtServiceTest {
    private final JwtConfig config = new JwtConfig();
    private UsuarioRepository repositorio;
    private JwtService servicio;
    private JwtEncoder encoder;
    private JwtDecoder decoder;
    private Usuario cuenta;

    private static String base64(String texto) {
        return Base64.getEncoder().encodeToString(texto.getBytes(StandardCharsets.UTF_8));
    }

    @BeforeEach
    void preparar() {
        SecretKey clave = config.jwtSecretKey(base64("radiojugoseo-jwt-solo-testing-0001"));
        repositorio = mock(UsuarioRepository.class);
        encoder = config.jwtEncoder(clave);
        decoder = config.jwtDecoder(clave, repositorio);
        servicio = new JwtService(encoder, clave);
        cuenta = new Usuario();
        cuenta.setId(7L);
        cuenta.setActivo(true);
        cuenta.setVersionCuenta(3L);
        when(repositorio.findById(7L)).thenReturn(Optional.of(cuenta));
    }

    @Test
    void accesoFirmadoContieneIdentidadRolVersionYVigencia() {
        Jwt jwt = decoder.decode(servicio.generarToken(7L, "cliente@gmail.com", "Cliente", 3L));
        assertEquals("7", jwt.getSubject());
        assertEquals("radiojugoseo-usuarios", jwt.getClaimAsString("iss"));
        assertEquals("cliente@gmail.com", jwt.getClaimAsString("correo"));
        assertEquals("Cliente", jwt.getClaimAsString("rol"));
        assertEquals("acceso", jwt.getClaimAsString("tipo"));
        assertEquals(3L, ((Number) jwt.getClaim("versionCuenta")).longValue());
        assertEquals(Duration.ofHours(1), Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()));
    }

    @Test
    void renovacionFirmadaTieneVigenciaDeSieteDias() {
        Jwt jwt = servicio.validarTokenRenovacion(servicio.generarTokenRenovacion(7L, 3L));
        assertEquals("renovacion", jwt.getClaimAsString("tipo"));
        assertEquals("7", jwt.getSubject());
        assertEquals(3L, ((Number) jwt.getClaim("versionCuenta")).longValue());
        assertEquals(Duration.ofDays(7), Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()));
    }

    @Test
    void noIntercambiaTokensDeAccesoYRenovacion() {
        assertThrows(JwtException.class, () -> decoder.decode(servicio.generarTokenRenovacion(7L, 3L)));
        assertThrows(JwtException.class, () -> servicio.validarTokenRenovacion(servicio.generarToken(7L, "cliente@gmail.com", "Cliente", 3L)));
    }

    @Test
    void rechazaFirmaConOtraClave() {
        SecretKey otra = config.jwtSecretKey(base64("otra-clave-ficticia-para-pruebas-0002"));
        JwtService ajeno = new JwtService(config.jwtEncoder(otra), otra);
        assertThrows(JwtException.class, () -> decoder.decode(ajeno.generarToken(7L, "cliente@gmail.com", "Cliente", 3L)));
        assertThrows(JwtException.class, () -> servicio.validarTokenRenovacion(ajeno.generarTokenRenovacion(7L, 3L)));
    }

    @Test
    void rechazaCuentaInactiva() {
        cuenta.setActivo(false);
        assertThrows(JwtException.class, () -> decoder.decode(servicio.generarToken(7L, "cliente@gmail.com", "Cliente", 3L)));
    }

    @Test
    void rechazaCuentaEliminada() {
        when(repositorio.findById(7L)).thenReturn(Optional.empty());
        assertThrows(JwtException.class, () -> decoder.decode(servicio.generarToken(7L, "cliente@gmail.com", "Cliente", 3L)));
    }

    @Test
    void rechazaVersionRevocadaONula() {
        String token = servicio.generarToken(7L, "cliente@gmail.com", "Cliente", 3L);
        cuenta.setVersionCuenta(4L);
        assertThrows(JwtException.class, () -> decoder.decode(token));
        cuenta.setVersionCuenta(null);
        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    private String token(String emisor, String sujeto, Object version, String tipo, boolean expirado) {
        Instant ahora = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder().issuer(emisor).subject(sujeto)
                .issuedAt(ahora.minusSeconds(7200))
                .expiresAt(expirado ? ahora.minusSeconds(3600) : ahora.plusSeconds(3600))
                .claim("tipo", tipo);
        if (version != null) claims.claim("versionCuenta", version);
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
    }

    @Test
    void rechazaTokensExpiradosYEmisorIncorrecto() {
        for (String tipo : new String[]{"acceso", "renovacion"}) {
            JwtDecoder lector = tipo.equals("acceso") ? decoder : servicio::validarTokenRenovacion;
            assertThrows(JwtException.class, () -> lector.decode(token("radiojugoseo-usuarios", "7", 3L, tipo, true)));
            assertThrows(JwtException.class, () -> lector.decode(token("emisor-ajeno", "7", 3L, tipo, false)));
        }
    }

    @Test
    void rechazaSujetoNoNumericoYVersionAusenteOInvalida() {
        assertThrows(JwtException.class, () -> decoder.decode(token("radiojugoseo-usuarios", "abc", 3L, "acceso", false)));
        assertThrows(JwtException.class, () -> decoder.decode(token("radiojugoseo-usuarios", "7", null, "acceso", false)));
        assertThrows(JwtException.class, () -> decoder.decode(token("radiojugoseo-usuarios", "7", "3", "acceso", false)));
    }

    @Test
    void rechazaClaveBase64InvalidaOCorta() {
        assertThrows(IllegalStateException.class, () -> config.jwtSecretKey("%%%"));
        assertThrows(IllegalStateException.class, () -> config.jwtSecretKey(base64("corta")));
    }
}
