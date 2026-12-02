package io.github.ltacode.aichatbot.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.conversation.Conversation;
import io.github.ltacode.aichatbot.conversation.ConversationOwnershipService;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.message.CustomerMessageController;
import io.github.ltacode.aichatbot.message.CustomerMessageRequest;
import io.github.ltacode.aichatbot.message.CustomerMessageResponse;
import io.github.ltacode.aichatbot.message.CustomerMessageService;
import io.github.ltacode.aichatbot.message.SenderType;
import io.github.ltacode.aichatbot.session.GuestAuthenticationService;
import io.github.ltacode.aichatbot.session.GuestPrincipal;
import io.github.ltacode.aichatbot.session.GuestSessionController;
import io.github.ltacode.aichatbot.session.GuestSessionResponse;
import io.github.ltacode.aichatbot.session.GuestSessionService;
import io.github.ltacode.aichatbot.staff.StaffAuthentication;
import io.github.ltacode.aichatbot.web.GuestConversationMvcConfiguration;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocketHandshakeException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.apache.catalina.util.ServerInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(classes = SecurityTransportSmokeTest.TransportConfiguration.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "chatbot.websocket.allowed-origins=http://localhost:8080"})
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class SecurityTransportSmokeTest {
    @MockitoBean private io.github.ltacode.aichatbot.customer.CustomerAuthService customerAuth;
    private static final String ORIGIN = "http://localhost:8080";
    private static final String GUEST_TOKEN = "A".repeat(43);
    private static final UUID CHAT_ID = UUID.fromString("00000001-1111-4111-8111-000000000001");
    private static final UUID CLIENT_ID = UUID.fromString("00000002-1111-4111-8111-000000000002");
    private static final GuestPrincipal GUEST = new GuestPrincipal(UUID.fromString("00000003-1111-4111-8111-000000000003"));
    private static final String REQUEST_ID = "00000004-1111-4111-8111-000000000004";
    private static final String SESSION_PATH = "/api/v1/guest-sessions";
    private static final String MESSAGE_PATH = "/api/v1/conversations/" + CHAT_ID + "/messages";
    private static final String DESTINATION = "/queue/conversations/" + CHAT_ID + "/messages";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(4)).build();

    @LocalServerPort private int port;
    @Autowired private ObjectMapper mapper;
    @Autowired private ServletWebServerApplicationContext context;
    @Autowired private SimpMessagingTemplate broker;
    @Autowired private TransportEvents events;
    @MockitoBean private GuestAuthenticationService guestAuthentication;
    @MockitoBean private StaffAuthentication staffAuthentication;
    @MockitoBean private ConversationRepository conversations;
    @MockitoBean private ConversationOwnershipService ownership;
    @MockitoBean private GuestSessionService sessions;
    @MockitoBean private CustomerMessageService messages;
    @MockitoBean private PlatformTransactionManager transactions;

    @BeforeEach
    void useSyntheticGuest() {
        when(customerAuth.mayUseGuest(GUEST.sessionId(),null)).thenReturn(true);
        events.subscribers.clear();
        when(guestAuthentication.authenticate(GUEST_TOKEN))
                .thenReturn(new GuestAuthenticationService.Authentication(Optional.of(GUEST), false));
        when(ownership.findOwned(CHAT_ID, GUEST)).thenReturn(Optional.of(new Conversation()));
    }

    @Test
    void confirmsActualEmbeddedTomcatVersion() {
        assertThat(context.getWebServer()).isInstanceOf(TomcatWebServer.class);
        assertThat(ServerInfo.getServerInfo()).isEqualTo("Apache Tomcat/10.1.62");
        System.out.println("BE41 RUNTIME PASS | " + ServerInfo.getServerInfo() + " | loopback embedded server");
    }

    @ParameterizedTest
    @ValueSource(ints = {1_023, 1_024, 1_025})
    void guestSessionCountsActualChunkedBytes(int length) throws Exception {
        var fixture = new GuestSessionResponse("synthetic-only-response-token", CHAT_ID, ConversationStatus.BOT_ACTIVE,
                Instant.EPOCH, Instant.EPOCH.plusSeconds(7_200));
        when(sessions.create()).thenReturn(fixture);
        var response = chunkedPost(SESSION_PATH, "application/json", padded("{}", length));
        if (length <= 1_024) {
            assertThat(response.statusCode()).isEqualTo(201);
            assertThat(mapper.readTree(response.body()).path("conversationId").asText()).isEqualTo(CHAT_ID.toString());
            verify(sessions).create();
            verifyNoMoreInteractions(sessions);
        } else {
            assertError(response, 400, "VALIDATION_ERROR");
            verifyNoInteractions(sessions);
        }
        reportBoundary("Guest session", length, response.statusCode());
    }

    @ParameterizedTest
    @ValueSource(ints = {65_535, 65_536, 65_537})
    void customerMessageCountsActualChunkedUtf8Bytes(int length, CapturedOutput output) throws Exception {
        String content = "Tin nhắn kiểm thử 🎧";
        String json = mapper.writeValueAsString(Map.of("clientMessageId", CLIENT_ID, "content", content));
        assertThat(json.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(json.length());
        var input = new CustomerMessageRequest(CLIENT_ID, content);
        var fixture = new CustomerMessageResponse(UUID.randomUUID(), CHAT_ID, CLIENT_ID, "1", SenderType.CUSTOMER,
                content, null, Instant.EPOCH);
        when(messages.send(CHAT_ID, GUEST, input)).thenReturn(new CustomerMessageService.SendResult(fixture, true));
        var response = chunkedPost(MESSAGE_PATH, "application/json", padded(json, length));
        if (length <= 65_536) {
            assertThat(response.statusCode()).isEqualTo(201);
            assertThat(mapper.readTree(response.body()).path("content").asText()).isEqualTo(content);
            verify(messages).send(CHAT_ID, GUEST, input);
            verifyNoMoreInteractions(messages);
        } else {
            assertError(response, 400, "VALIDATION_ERROR");
            assertThat(response.body()).doesNotContain(content);
            assertThat(output.getAll()).doesNotContain(content, GUEST_TOKEN);
            verifyNoInteractions(messages);
        }
        reportBoundary("CUSTOMER message", length, response.statusCode());
    }

    @Test
    void malformedJsonAndUnsupportedMediaDoNotReachWriteServices(CapturedOutput output) throws Exception {
        String marker = "BE41-synthetic-body-marker";
        for (String path : new String[]{SESSION_PATH, MESSAGE_PATH}) {
            var invalid = chunkedPost(path, "application/json", ("{\"" + marker).getBytes(StandardCharsets.UTF_8));
            assertError(invalid, 400, "VALIDATION_ERROR");
            assertThat(invalid.body()).doesNotContain(marker);
            assertError(chunkedPost(path, "text/plain", "{}".getBytes(StandardCharsets.UTF_8)),
                    415, "UNSUPPORTED_MEDIA_TYPE");
        }
        verifyNoInteractions(sessions, messages);
        assertThat(output.getAll()).doesNotContain(marker, GUEST_TOKEN);
        System.out.println("BE41 HTTP PASS | malformed JSON 400 | unsupported media 415 | no service invocation | redacted");
    }

    @Test
    void guestSessionStillAcceptsAnAbsentBody() throws Exception {
        when(sessions.create()).thenReturn(new GuestSessionResponse("synthetic-only-response-token", CHAT_ID,
                ConversationStatus.BOT_ACTIVE, Instant.EPOCH, Instant.EPOCH.plusSeconds(7_200)));
        var request = HttpRequest.newBuilder(httpUri(SESSION_PATH)).timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        assertThat(HTTP.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(201);
        verify(sessions).create();
    }

    @Test
    void rejectsUnapprovedOriginAndSubprotocolBeforeUpgrade() {
        assertUpgradeDenied("http://localhost:5174", "v12.stomp", 403);
        assertUpgradeDenied(null, "v12.stomp", 403);
        assertUpgradeDenied(ORIGIN, "v11.stomp", 400);
        System.out.println("BE41 WS PASS | exact Origin and required STOMP 1.2 checked by embedded container");
    }

    @Test
    void authenticatesConnectAndRegistersOnlyAuthorizedSubscriptions(CapturedOutput output) throws Exception {
        when(conversations.existsByIdAndCustomerSessionId(CHAT_ID, GUEST.sessionId())).thenReturn(true);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        try (var socket = openSocket(ORIGIN, "v12.stomp")) {
            socket.send("CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Guest " + GUEST_TOKEN + "\n\n");
            assertThat(socket.frame()).startsWith("CONNECTED\n").contains("version:1.2");
            socket.subscribe("owned", "/user" + DESTINATION);
            String subscriber = events.subscribers.poll(4, TimeUnit.SECONDS);
            assertThat(subscriber).isNotNull();
            broker.convertAndSendToUser(subscriber, DESTINATION, "synthetic-be41-notification");
            assertThat(socket.frame()).startsWith("MESSAGE\n").contains("subscription:owned", "synthetic-be41-notification");

            socket.subscribe("other", "/user/queue/conversations/" + UUID.randomUUID() + "/messages");
            assertThat(socket.error("FORBIDDEN")).doesNotContain(GUEST_TOKEN);
        }
        assertThat(events.subscribers).isEmpty();
        assertThat(output.getAll()).doesNotContain(GUEST_TOKEN);
        System.out.println("BE41 WS PASS | authorized CONNECT and actual broker delivery | cross-owner SUBSCRIBE denied | close=1002");
    }

    @Test
    void rejectsUnauthenticatedConnectAndClosesTheSocket() throws Exception {
        try (var socket = openSocket(ORIGIN, "v12.stomp")) {
            socket.send("CONNECT\naccept-version:1.2\nhost:localhost\n\n");
            socket.error("UNAUTHENTICATED");
        }
        verifyNoInteractions(guestAuthentication, conversations);
        System.out.println("BE41 WS PASS | unauthenticated CONNECT rejected | sanitized ERROR | close=1002");
    }

    private HttpResponse<String> chunkedPost(String path, String contentType, byte[] body) throws Exception {
        var bytes = HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body));
        assertThat(bytes.contentLength()).isEqualTo(-1);
        var request = HttpRequest.newBuilder(httpUri(path)).timeout(Duration.ofSeconds(5))
                .header("Content-Type", contentType).header("X-Request-ID", REQUEST_ID).POST(bytes);
        if (MESSAGE_PATH.equals(path)) {
            request.header("Authorization", "Guest " + GUEST_TOKEN);
        }
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertError(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().allValues("X-Request-ID")).containsExactly(REQUEST_ID);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(value -> assertThat(value).startsWith("application/json"));
        var error = mapper.readTree(response.body());
        assertThat(error.path("code").asText()).isEqualTo(code);
        assertThat(error.path("requestId").asText()).isEqualTo(REQUEST_ID);
        assertThat(error.path("details").isObject()).isTrue();
        assertThat(response.body()).doesNotContain(GUEST_TOKEN, "stackTrace");
    }

    private static byte[] padded(String body, int bytes) {
        int padding = bytes - body.getBytes(StandardCharsets.UTF_8).length;
        byte[] result = (body + " ".repeat(padding)).getBytes(StandardCharsets.UTF_8);
        assertThat(result).hasSize(bytes);
        return result;
    }

    private static void reportBoundary(String route, int bytes, int status) {
        System.out.printf("BE41 HTTP PASS | %s | received bytes=%d | no Content-Length | chunked | HTTP %d%n", route, bytes, status);
    }

    private URI httpUri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private ChatWebSocketIT.Socket openSocket(String origin, String protocol) {
        return ChatWebSocketIT.Socket.open(HTTP, URI.create("ws://127.0.0.1:" + port + "/ws/chat"), origin, protocol);
    }

    private void assertUpgradeDenied(String origin, String protocol, int status) {
        assertThatThrownBy(() -> openSocket(origin, protocol)).isInstanceOf(CompletionException.class)
                .cause().isInstanceOfSatisfying(WebSocketHandshakeException.class,
                        failure -> assertThat(failure.getResponse().statusCode()).isEqualTo(status));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class,
            FlywayAutoConfiguration.class})
    @Import({GuestSessionController.class, CustomerMessageController.class, GuestConversationMvcConfiguration.class,
            ChatWebSocketConfiguration.class})
    static class TransportConfiguration {
        @Bean
        TransportEvents transportEvents() {
            return new TransportEvents();
        }

        @Bean
        Filter verifyChunkedFraming() {
            return (request, response, chain) -> {
                var http = (HttpServletRequest) request;
                if ("POST".equals(http.getMethod()) && http.getContentType() != null) {
                    assertThat(http.getContentLengthLong()).isEqualTo(-1);
                    assertThat(http.getHeader("Transfer-Encoding")).isEqualToIgnoringCase("chunked");
                }
                chain.doFilter(request, response);
            };
        }
    }

    static class TransportEvents {
        private final LinkedBlockingQueue<String> subscribers = new LinkedBlockingQueue<>();

        @EventListener
        void subscribed(SessionSubscribeEvent event) {
            subscribers.add(event.getUser().getName());
        }
    }
}
