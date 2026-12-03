package cl.radiojugoseo.usuariosroles.controller;

import cl.radiojugoseo.usuariosroles.entity.Rol;
import cl.radiojugoseo.usuariosroles.entity.Usuario;
import cl.radiojugoseo.usuariosroles.repository.RolRepository;
import cl.radiojugoseo.usuariosroles.repository.UsuarioRepository;
import cl.radiojugoseo.usuariosroles.service.JwtService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import javax.sql.DataSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:usuarios_integracion_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.sql.init.mode=never",
    "JWT_SECRET=cmFkaW9qdWdvc2VvLWp3dC1zb2xvLXRlc3RpbmctMDAwMQ=="
})
class UsuariosIntegracionTest {
    private static final String AUTH = "/api/v1/auth";
    private static final String USUARIOS = "/api/v1/usuarios";
    private static final String PASSWORD = "Clave123";
    private static final String REGISTRO = """
        {"nombre":"Ana","apellido":"Prueba","correo":"ana@gmail.com","password":"Clave123",
         "run":"123456785","fechaNacimiento":"1999-01-01","direccion":"Calle de prueba",
         "region":"Valparaíso","comuna":"Viña del Mar","tipo":"Socio VIP"}
        """;
    private static final String INTERNO = """
        {"nombre":"Locutor","apellido":"Nuevo","correo":"nuevo@jugoseo.com","password":"Clave123","rol":"Locutor"}
        """;
    private static final String ACTUALIZAR = """
        {"nombre":"Nombre editado","apellido":"Prueba","rol":"Administrador","tipo":null,"password":"Nueva123"}
        """;

    @Autowired WebApplicationContext contexto;
    @Autowired DataSource dataSource;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JwtService jwt;
    private MockMvc mvc;
    private Usuario administrador;
    private Usuario locutor;
    private Rol rolCliente;

    @BeforeEach
    void preparar() throws Exception {
        try (var conexion = dataSource.getConnection()) {
            assertTrue(conexion.getMetaData().getURL().startsWith("jdbc:h2:mem:usuarios_integracion_test"), "La prueba exige su base H2 aislada");
        }
        usuarios.deleteAll();
        roles.deleteAll();
        rolCliente = roles.save(new Rol("Cliente"));
        Rol rolAdmin = roles.save(new Rol("Administrador"));
        Rol rolLocutor = roles.save(new Rol("Locutor"));
        administrador = crearCuenta("admin.prueba@jugoseo.com", rolAdmin);
        locutor = crearCuenta("locutor.prueba@jugoseo.com", rolLocutor);
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }

    private Usuario crearCuenta(String correo, Rol rol) {
        Usuario u = new Usuario();
        u.setNombre("Usuario");
        u.setApellido("Prueba");
        u.setCorreo(correo);
        u.setRol(rol);
        u.setPasswordHash(encoder.encode(PASSWORD));
        if ("Cliente".equals(rol.getNombre())) u.setTipo("Socio VIP");
        return usuarios.saveAndFlush(u);
    }

    private String bearer(Usuario u, String rol) {
        return "Bearer " + jwt.generarToken(u.getId(), u.getCorreo(), rol, u.getVersionCuenta());
    }

    private String admin() { return bearer(administrador, "Administrador"); }
    private String loginBody(String correo, String password) {
        return "{\"correo\":\"" + correo + "\",\"password\":\"" + password + "\"}";
    }
    private String campo(MvcResult resultado, String nombre) throws Exception {
        return JsonPath.read(resultado.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8), "$." + nombre).toString();
    }
    private String renovar(String token) { return "{\"tokenRenovacion\":\"" + token + "\"}"; }

    @Test
    void registroLoginIdentidadYRenovacionReales() throws Exception {
        mvc.perform(post(AUTH + "/registro").contentType(APPLICATION_JSON).content(REGISTRO))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.rol").value("Cliente"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        Usuario guardado = usuarios.findByCorreoIgnoreCase("ana@gmail.com").orElseThrow();
        assertNotEquals(PASSWORD, guardado.getPasswordHash());
        assertTrue(encoder.matches(PASSWORD, guardado.getPasswordHash()));
        assertNotNull(guardado.getFechaCreacion());
        assertEquals("123456785", guardado.getRun());
        assertEquals("Viña del Mar", guardado.getComuna());
        MvcResult login = mvc.perform(post(AUTH + "/login").contentType(APPLICATION_JSON).content(loginBody("ana@gmail.com", PASSWORD)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rol").value("Cliente"))
                .andExpect(jsonPath("$.token").isNotEmpty()).andExpect(jsonPath("$.tokenRenovacion").isNotEmpty()).andReturn();
        String acceso = campo(login, "token");
        String refresh = campo(login, "tokenRenovacion");
        mvc.perform(get(USUARIOS + "/me").header("Authorization", "Bearer " + acceso))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correo").value("ana@gmail.com"))
                .andExpect(jsonPath("$.id").value(guardado.getId().toString()));
        MvcResult nueva = mvc.perform(post(AUTH + "/renovar").contentType(APPLICATION_JSON).content(renovar(refresh)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tokenRenovacion").value(refresh)).andReturn();
        mvc.perform(get(USUARIOS + "/me").header("Authorization", "Bearer " + campo(nueva, "token")))
                .andExpect(status().isOk());
    }

    @Test
    void rechazaCorreoYRunDuplicados() throws Exception {
        mvc.perform(post(AUTH + "/registro").contentType(APPLICATION_JSON).content(REGISTRO)).andExpect(status().isCreated());
        mvc.perform(post(AUTH + "/registro").contentType(APPLICATION_JSON).content(REGISTRO))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.mensaje").isNotEmpty());
        mvc.perform(post(AUTH + "/registro").contentType(APPLICATION_JSON).content(REGISTRO.replace("ana@gmail.com", "otra@gmail.com")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.mensaje").value("El RUN ya está registrado"));
        assertEquals(3, usuarios.count());
    }

    @Test
    void rechazaRegistroInvalidoYJsonMalformado() throws Exception {
        for (String datos : new String[]{REGISTRO.replace("123456785", "123456780"), REGISTRO.replace("Viña del Mar", "Temuco"), REGISTRO.replace("ana@gmail.com", "ana@jugoseo.com"), REGISTRO.replace("Clave123", "corta"), REGISTRO.replace("1999-01-01", "2999-01-01")}) {
            mvc.perform(post(AUTH + "/registro").contentType(APPLICATION_JSON).content(datos))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.mensaje").isNotEmpty());
        }
        mvc.perform(post(AUTH + "/registro").contentType(APPLICATION_JSON).content("{invalido"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.mensaje").isNotEmpty());
        assertEquals(2, usuarios.count());
    }

    @Test
    void rechazaCredencialesIncorrectasYTokensDeTipoEquivocado() throws Exception {
        mvc.perform(post(AUTH + "/login").contentType(APPLICATION_JSON).content(loginBody(locutor.getCorreo(), "Incorrecta"))).andExpect(status().isUnauthorized());
        mvc.perform(post(AUTH + "/renovar").contentType(APPLICATION_JSON).content(renovar("invalido"))).andExpect(status().isUnauthorized());
        mvc.perform(post(AUTH + "/renovar").contentType(APPLICATION_JSON).content(renovar(admin().substring(7)))).andExpect(status().isUnauthorized());
        mvc.perform(get(USUARIOS + "/me").header("Authorization", "Bearer " + jwt.generarTokenRenovacion(locutor.getId(), locutor.getVersionCuenta()))).andExpect(status().isUnauthorized());
    }

    @Test
    void rolesNoAdministrativosNoPuedenRealizarCrud() throws Exception {
        Usuario cliente = crearCuenta("cliente@gmail.com", rolCliente);
        for (String token : new String[]{bearer(cliente, "Cliente"), bearer(locutor, "Locutor")}) {
            mvc.perform(get(USUARIOS).header("Authorization", token)).andExpect(status().isForbidden());
            mvc.perform(post(USUARIOS).header("Authorization", token).contentType(APPLICATION_JSON).content(INTERNO)).andExpect(status().isForbidden());
            mvc.perform(put(USUARIOS + "/" + locutor.getId()).header("Authorization", token).contentType(APPLICATION_JSON).content(ACTUALIZAR)).andExpect(status().isForbidden());
            mvc.perform(delete(USUARIOS + "/" + locutor.getId()).header("Authorization", token)).andExpect(status().isForbidden());
            mvc.perform(get(USUARIOS + "/me").header("Authorization", token)).andExpect(status().isOk());
        }
        mvc.perform(get(USUARIOS)).andExpect(status().isUnauthorized());
        assertEquals(3, usuarios.count());
    }

    @Test
    void administradorCreaListaActualizaYEliminaCuentaInterna() throws Exception {
        String token = admin();
        mvc.perform(post(USUARIOS).header("Authorization", token).contentType(APPLICATION_JSON).content(INTERNO))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.rol").value("Locutor"));
        Usuario creado = usuarios.findByCorreoIgnoreCase("nuevo@jugoseo.com").orElseThrow();
        mvc.perform(get(USUARIOS).header("Authorization", token)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
        mvc.perform(put(USUARIOS + "/" + creado.getId()).header("Authorization", token).contentType(APPLICATION_JSON).content(ACTUALIZAR))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rol").value("Administrador"))
                .andExpect(jsonPath("$.nombre").value("Nombre editado"));
        Usuario editado = usuarios.findById(creado.getId()).orElseThrow();
        assertEquals(1L, editado.getVersionCuenta());
        assertTrue(encoder.matches("Nueva123", editado.getPasswordHash()));
        mvc.perform(delete(USUARIOS + "/" + creado.getId()).header("Authorization", token)).andExpect(status().isNoContent());
        assertFalse(usuarios.existsById(creado.getId()));
    }

    @Test
    void cambioDeCuentaRevocaAccesoYRenovacionAnteriores() throws Exception {
        String acceso = bearer(locutor, "Locutor");
        String refresh = jwt.generarTokenRenovacion(locutor.getId(), locutor.getVersionCuenta());
        mvc.perform(put(USUARIOS + "/" + locutor.getId()).header("Authorization", admin()).contentType(APPLICATION_JSON).content(ACTUALIZAR)).andExpect(status().isOk());
        mvc.perform(get(USUARIOS + "/me").header("Authorization", acceso)).andExpect(status().isUnauthorized());
        mvc.perform(post(AUTH + "/renovar").contentType(APPLICATION_JSON).content(renovar(refresh))).andExpect(status().isUnauthorized());
        mvc.perform(post(AUTH + "/login").contentType(APPLICATION_JSON).content(loginBody(locutor.getCorreo(), "Nueva123")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rol").value("Administrador"));
    }

    @Test
    void administradorNoPuedeModificarNiEliminarSuPropiaCuenta() throws Exception {
        mvc.perform(put(USUARIOS + "/" + administrador.getId()).header("Authorization", admin()).contentType(APPLICATION_JSON).content(ACTUALIZAR)).andExpect(status().isForbidden());
        mvc.perform(delete(USUARIOS + "/" + administrador.getId()).header("Authorization", admin())).andExpect(status().isForbidden());
        assertTrue(usuarios.existsById(administrador.getId()));
    }

    @Test
    void rechazaOperacionesSobreCuentaInexistenteYConversionDeCliente() throws Exception {
        mvc.perform(put(USUARIOS + "/999999999").header("Authorization", admin()).contentType(APPLICATION_JSON).content(ACTUALIZAR)).andExpect(status().isNotFound());
        mvc.perform(delete(USUARIOS + "/999999999").header("Authorization", admin())).andExpect(status().isNotFound());
        Usuario cliente = crearCuenta("cliente@gmail.com", rolCliente);
        mvc.perform(put(USUARIOS + "/" + cliente.getId()).header("Authorization", admin()).contentType(APPLICATION_JSON).content(ACTUALIZAR)).andExpect(status().isBadRequest());
    }
}
