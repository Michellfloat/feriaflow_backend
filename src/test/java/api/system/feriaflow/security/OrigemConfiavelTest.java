package api.system.feriaflow.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.exception.BusinessException;

class OrigemConfiavelTest {

    private OrigemConfiavel origemConfiavel;

    @BeforeEach
    void setUp() {
        AppProperties props = mock(AppProperties.class);
        AppProperties.Cors cors = mock(AppProperties.Cors.class);
        when(props.cors()).thenReturn(cors);
        when(cors.allowedOrigins()).thenReturn(List.of("http://localhost:5173/"));
        origemConfiavel = new OrigemConfiavel(props);
    }

    @Test
    void aceitaOrigemConfiguradaNormalizandoBarraFinal() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Origin", "http://localhost:5173");

        assertDoesNotThrow(() -> origemConfiavel.exigir(req));
    }

    @Test
    void aceitaRequisicaoSemCabecalhoOrigin() {
        MockHttpServletRequest req = new MockHttpServletRequest();

        assertDoesNotThrow(() -> origemConfiavel.exigir(req));
    }

    @Test
    void rejeitaOrigemExternaCom403() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Origin", "https://site-malicioso.exemplo.com");

        BusinessException ex = assertThrows(BusinessException.class, () -> origemConfiavel.exigir(req));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }
}