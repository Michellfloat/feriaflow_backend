package api.system.feriaflow.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** GeraÃ§Ã£o e hash de tokens opacos (sem dependÃªncias de framework). */
public final class TokensOpacos {

    private static final SecureRandom ALEATORIO = new SecureRandom();

    private TokensOpacos() {
    }

    /** 256 bits de entropia, em Base64 URL-safe (43 caracteres, sem preenchimento). */
    public static String gerar() {
        byte[] bytes = new byte[32];
        ALEATORIO.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 em hexadecimal (64 caracteres). Como o token jÃ¡ Ã© aleatÃ³rio e longo, nÃ£o precisa de sal/KDF. */
    public static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponÃ­vel", e);
        }
    }
}