package api.system.feriaflow.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TokensOpacosTest {

    @Test
    void gerarProduzTokenUrlSafeDe256BitsUnico() {
        String t1 = TokensOpacos.gerar();
        String t2 = TokensOpacos.gerar();

        assertNotNull(t1);
        assertEquals(43, t1.length());
        assertTrue(t1.matches("^[A-Za-z0-9_-]{43}$"));
        assertNotEquals(t1, t2);
    }

    @Test
    void hashProduzSha256HexDeterministico() {
        String h1 = TokensOpacos.hash("token-exemplo");
        String h2 = TokensOpacos.hash("token-exemplo");
        String h3 = TokensOpacos.hash("outro-token");

        assertEquals(64, h1.length());
        assertTrue(h1.matches("^[0-9a-f]{64}$"));
        assertEquals(h1, h2);
        assertNotEquals(h1, h3);
    }
}