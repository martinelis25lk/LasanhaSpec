package br.com.lasanhaspec.market_service.config;

import br.com.lasanhaspec.market_service.controller.FipeController;
import br.com.lasanhaspec.market_service.dto.FipePriceResponseDTO;
import br.com.lasanhaspec.market_service.service.FipeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = FipeController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "spring.security.user.name=market_test",
        "spring.security.user.password=market_pass"
})
class FipeControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private FipeService fipeService;

    @Test
    void shouldRejectUnauthenticatedRequestToFipePrice() throws Exception {
        mockMvc.perform(get("/market/fipe/price")
                        .param("brandCode", "26")
                        .param("modelCode", "5571")
                        .param("yearCode", "1995-1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldAllowAuthenticatedBasicRequestToFipePrice() throws Exception {
        when(fipeService.getPrice("26", "5571", "1995-1"))
                .thenReturn(new FipePriceResponseDTO("R$ 50.000,00", "BMW", "325i", "1995", "Gasolina", "009001-1", "dezembro de 2026"));

        String basicAuth = "Basic " + Base64.getEncoder()
                .encodeToString("market_test:market_pass".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(get("/market/fipe/price")
                        .header(HttpHeaders.AUTHORIZATION, basicAuth)
                        .param("brandCode", "26")
                        .param("modelCode", "5571")
                        .param("yearCode", "1995-1"))
                .andExpect(status().isOk());
    }
}
