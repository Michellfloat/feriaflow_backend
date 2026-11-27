package api.system.feriaflow.validation;

import java.nio.charset.StandardCharsets;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class SenhaForteValidator implements ConstraintValidator<SenhaForte, String> {

    private static final int MIN_CARACTERES = 8;
    private static final int MAX_BYTES_BCRYPT = 72;

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        return forte(value);
    }

    public static boolean forte(String senha) {
        if (senha == null || senha.length() < MIN_CARACTERES) {
            return false;
        }
        if (senha.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES_BCRYPT) {
            return false;
        }

        boolean temMaiuscula = false;
        boolean temMinuscula = false;
        boolean temNumero = false;
        boolean temSimbolo = false;

        for (int i = 0; i < senha.length();) {
            int cp = senha.codePointAt(i);
            if (Character.isWhitespace(cp)) {
                return false;
            }
            if (Character.isUpperCase(cp)) {
                temMaiuscula = true;
            } else if (Character.isLowerCase(cp)) {
                temMinuscula = true;
            } else if (Character.isDigit(cp)) {
                temNumero = true;
            } else {
                temSimbolo = true;
            }
            i += Character.charCount(cp);
        }

        return temMaiuscula && temMinuscula && temNumero && temSimbolo;
    }
}