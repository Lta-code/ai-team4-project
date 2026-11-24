package io.github.ltacode.aichatbot.health;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("foundation")
class HealthEndpointTest {

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void getHealthReturnsOnlyUpAsJson() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/health", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        assertThat(objectMapper.readTree(response.getBody()))
                .isEqualTo(objectMapper.readTree("{\"status\":\"UP\"}"));
    }

    @Test
    void postHealthIsNotAllowed() {
        ResponseEntity<String> response = http.postForEntity("/health", null, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getHeaders().getAllow()).contains(HttpMethod.GET);
    }

    @Test
    void unimplementedBusinessRouteReturnsNotFound() {
        ResponseEntity<String> response = http.getForEntity(
                "/api/v1/conversations/00000001-1111-4111-8111-000000000001/messages", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void errorResponseDoesNotExposeExceptionDetails() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/missing?trace=true", String.class);
        JsonNode body = objectMapper.readTree(response.getBody());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(body.has("exception")).isFalse();
        assertThat(body.has("trace")).isFalse();
        assertThat(body.has("message")).isFalse();
    }
}
