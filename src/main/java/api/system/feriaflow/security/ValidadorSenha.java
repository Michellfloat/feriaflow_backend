package api.system.feriaflow.security;

import api.system.feriaflow.exception.BusinessException;

/** Valida política mínima de complexidade de senha (8+ caracteres, maiúscula, minúscula, número e símbolo). */
public final class ValidadorSenha {

    private ValidadorSenha() {
    }

    public static void validar(String senha) {
        if (senha == null || senha.length() < 8 || senha.length() > 128) {
            throw new BusinessException("A senha deve ter entre 8 e 128 caracteres.");
        }
        boolean temMaiuscula = false;
        boolean temMinuscula = false;
        boolean temDigito = false;
        boolean temEspecial = false;

        for (int i = 0; i < senha.length(); i++) {
            char c = senha.charAt(i);
            if (Character.isUpperCase(c)) {
                temMaiuscula = true;
            } else if (Character.isLowerCase(c)) {
                temMinuscula = true;
            } else if (Character.isDigit(c)) {
                temDigito = true;
            } else {
                temEspecial = true;
            }
        }

        if (!temMaiuscula || !temMinuscula || !temDigito || !temEspecial) {
            throw new BusinessException(
                    "A senha deve conter ao menos uma letra maiúscula, uma minúscula, um número e um caractere especial.");
        }
    }
}