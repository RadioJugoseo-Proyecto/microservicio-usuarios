package cl.radiojugoseo.usuariosroles.dto;

import java.time.LocalDate;
import java.util.Map;

import jakarta.validation.Validation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RegistroUsuarioRequestTest {

    private RegistroUsuarioRequest registro(
            String region, String comuna) {

        return new RegistroUsuarioRequest(
                "Ana",
                "Prueba",
                "ana@gmail.com",
                "Clave123",
                "123456785",
                LocalDate.of(1999, 1, 1),
                null,
                region,
                comuna,
                "Socio VIP"
        );
    }

    private static final Map<String, String> COMUNAS = Map.of(
            "Región Metropolitana", "Santiago",
            "Valparaíso", "Viña del Mar",
            "O'Higgins", "Rancagua",
            "Maule", "Talca",
            "Biobío", "Concepción",
            "Araucanía", "Temuco",
            "Los Lagos", "Puerto Montt",
            "Antofagasta", "Calama",
            "Coquimbo", "La Serena"
    );

    @Test
    void aceptaComunasCorrespondientesATodasLasRegiones() {

        COMUNAS.forEach((region, comuna) ->
                assertTrue(
                        registro(region, comuna)
                                .isComunaValidaParaRegion(),
                        region + " - " + comuna
                )
        );
    }

    @Test
    void rechazaComunasDeOtrasRegiones() {

        COMUNAS.forEach((region, comuna) ->
                COMUNAS.forEach((otraRegion, otraComuna) -> {

                    if (!region.equals(otraRegion)) {
                        assertFalse(
                                registro(region, otraComuna)
                                        .isComunaValidaParaRegion(),
                                region + " - " + otraComuna
                        );
                    }
                })
        );
    }

    @Test
    void rechazaRegionesNoReconocidas() {

        assertFalse(
                registro("Region inexistente", "Santiago")
                        .isComunaValidaParaRegion()
        );
    }

    @Test
    void delegaCamposVaciosALasValidacionesObligatorias() {

        assertTrue(
                registro(null, "Santiago")
                        .isComunaValidaParaRegion()
        );

        assertTrue(
                registro(" ", "Santiago")
                        .isComunaValidaParaRegion()
        );

        assertTrue(
                registro("Valparaíso", null)
                        .isComunaValidaParaRegion()
        );

        assertTrue(
                registro("Valparaíso", " ")
                        .isComunaValidaParaRegion()
        );
    }

    @Test
    void validadorRechazaRegionYComunaVacias() {

        try (var factory = Validation
                .buildDefaultValidatorFactory()) {

            var validator = factory.getValidator();

            var errores = validator.validate(
                    registro("", "")
            );

            assertTrue(errores.stream().anyMatch(error ->
                    error.getPropertyPath().toString()
                            .equals("region")
            ));

            assertTrue(errores.stream().anyMatch(error ->
                    error.getPropertyPath().toString()
                            .equals("comuna")
            ));
        }
    }

    @Test
    void aceptaRegistroValidoSinDireccionOpcional() {

        try (var factory = Validation
                .buildDefaultValidatorFactory()) {

            var validator = factory.getValidator();

            assertTrue(
                    validator.validate(
                            registro("Valparaíso", "Viña del Mar")
                    ).isEmpty()
            );
        }
    }
}