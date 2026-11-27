package api.system.feriaflow.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SenhaForteValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = { "Admin@12345", "Senha#Forte9", "aB3$aB3$", "PÃ£o&CafÃ©2026" })
    void aceitaSenhasFortes(String senha) {
        assertThat(SenhaForteValidator.forte(senha)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = { "curt1A!", "semmaiuscula1!", "SEMMINUSCULA1!", "SemNumero!!", "SemSimbolo123",
            "Com espaco so 1A" })
    void recusaSenhasFracas(String senha) {
        assertThat(SenhaForteValidator.forte(senha)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = { "Abcdef1!" })
    void exatamenteOitoCaracteresEhAceito(String senha) {
        assertThat(senha).hasSize(8);
        assertThat(SenhaForteValidator.forte(senha)).isTrue();
    }

    @org.junit.jupiter.api.Test
    void recusaNuloEMaisDe72Bytes() {
        assertThat(SenhaForteValidator.forte(null)).isFalse();
        assertThat(SenhaForteValidator.forte("Aa1!" + "x".repeat(70))).isFalse();
    }

    @org.junit.jupiter.api.Test
    void nuloEhValidoParaOValidatorPoisONotBlankCuidaDisso() {
        assertThat(new SenhaForteValidator().isValid(null, null)).isTrue();
    }
}