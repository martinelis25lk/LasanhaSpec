package br.com.lasanhaspec.carservice.infrastructure.client;

import br.com.lasanhaspec.carservice.dto.FipeResponseDTO;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class MarketServiceClientTest {

    @Test
    void shouldSendBasicAuthHeaderWhenCallingMarketService() {
        AtomicReference<ClientRequest> captured = new AtomicReference<>();

        ExchangeFunction exchange = request -> {
            captured.set(request);
            String json = "{\"valor\":\"R$ 85.000,00\",\"codigoFipe\":\"009123-4\",\"mesReferencia\":\"dezembro de 2026\"}";
            return Mono.just(ClientResponse.create(HttpStatus.OK)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .body(json)
                    .build());
        };

        WebClient.Builder builder = WebClient.builder().exchangeFunction(exchange);
        MarketServiceClient client = new MarketServiceClient(builder, "http://localhost:8081", "market_user", "s3cr3t");

        FipeResponseDTO response = client.getFipePrice("26", "5571", "1995-1");

        assertNotNull(response);
        assertEquals("R$ 85.000,00", response.getValor());
        assertNotNull(captured.get());

        String expectedAuth = "Basic " + Base64.getEncoder()
                .encodeToString("market_user:s3cr3t".getBytes(StandardCharsets.UTF_8));
        assertEquals(expectedAuth, captured.get().headers().getFirst(HttpHeaders.AUTHORIZATION));
    }
}
