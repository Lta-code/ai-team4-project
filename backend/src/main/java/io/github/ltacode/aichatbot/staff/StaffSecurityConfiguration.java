package io.github.ltacode.aichatbot.staff;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.web.ApiResponses;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@Profile("(local | test) & !migration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(StaffSecuritySettings.class)
class StaffSecurityConfiguration {
    static final String CHALLENGE = "Bearer realm=\"staff\"";

    @Bean
    StaffSessions staffSessions(StaffSecuritySettings settings, ObjectProvider<Clock> clocks) {
        return new StaffSessions(clocks.getIfUnique(Clock::systemUTC), settings.sessionCapacity(), settings.sessionsPerAccount());
    }

    @Bean
    StaffAuthentication staffAuthentication(JdbcClient db, StaffSessions sessions) {
        return new StaffAuthentication(db, sessions);
    }

    @Bean
    StaffLoginThrottle staffLoginThrottle(StaffSecuritySettings settings, ObjectProvider<Clock> clocks) {
        return new StaffLoginThrottle(clocks.getIfUnique(Clock::systemUTC), settings);
    }

    @Bean
    SecurityFilterChain staffSecurity(HttpSecurity http, StaffAuthentication authentication, ObjectMapper mapper)
            throws Exception {
        var patterns = PathPatternRequestMatcher.withDefaults();
        RequestMatcher staff = patterns.matcher("/api/v1/staff/**");
        RequestMatcher admin = patterns.matcher("/api/v1/admin/**");
        RequestMatcher login = patterns.matcher(HttpMethod.POST, "/api/v1/auth/login");
        RequestMatcher logout = patterns.matcher(HttpMethod.POST, "/api/v1/auth/logout");
        RequestMatcher me = patterns.matcher(HttpMethod.GET, "/api/v1/auth/me");
        RequestMatcher staffQueue = patterns.matcher(HttpMethod.GET, StaffQueueController.PATH);
        return http.securityMatcher(new OrRequestMatcher(staff, admin,
                        patterns.matcher("/api/v1/auth/login"), patterns.matcher("/api/v1/auth/logout"), patterns.matcher("/api/v1/auth/me")))
                // This chain only accepts explicitly supplied Authorization headers and creates no auth cookies.
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(rules -> rules
                        .requestMatchers(login).permitAll()
                        .requestMatchers(logout, me).hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(staffQueue).hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(staff).hasRole("STAFF")
                        .requestMatchers(admin).hasRole("ADMIN")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, failure) -> writeError(mapper, request, response,
                                HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Thông tin xác thực không hợp lệ"))
                        .accessDeniedHandler((request, response, failure) -> writeError(mapper, request, response,
                                HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền truy cập")))
                .addFilterBefore(new StaffBearerFilter(authentication, mapper, login), AnonymousAuthenticationFilter.class)
                .build();
    }

    @Bean
    WebSecurityCustomizer sanitizedRejectedRequests(ObjectMapper mapper) {
        return security -> security.requestRejectedHandler((request, response, failure) ->
                writeError(mapper, request, response, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Đường dẫn không hợp lệ"));
    }

    private static void writeError(ObjectMapper mapper, HttpServletRequest request, HttpServletResponse response,
                                   HttpStatus status, String code, String message) throws IOException {
        UUID requestId = ApiResponses.requestId(request.getHeader(ApiResponses.REQUEST_ID));
        var result = ApiResponses.error(status, code, message, requestId == null ? UUID.randomUUID() : requestId);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        result.getHeaders().forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE);
        }
        mapper.writeValue(response.getOutputStream(), result.getBody());
    }

    private static final class StaffBearerFilter extends OncePerRequestFilter {
        private final StaffAuthentication authentication;
        private final ObjectMapper mapper;
        private final RequestMatcher login;

        private StaffBearerFilter(StaffAuthentication authentication, ObjectMapper mapper, RequestMatcher login) {
            this.authentication = authentication;
            this.mapper = mapper;
            this.login = login;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            return login.matches(request);
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String token = StaffSessions.bearer(request);
            if (token != null) {
                StaffPrincipal staff;
                try {
                    staff = authentication.resolve(token);
                } catch (StaffAuthentication.StaffUnavailable failure) {
                    writeError(mapper, request, response, HttpStatus.SERVICE_UNAVAILABLE,
                            "SERVICE_UNAVAILABLE", "Dịch vụ tạm thời không khả dụng");
                    return;
                }
                if (staff != null) {
                    var context = SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(staff, null,
                            List.of(new SimpleGrantedAuthority("ROLE_" + staff.role().name()))));
                    SecurityContextHolder.setContext(context);
                }
            }
            chain.doFilter(request, response);
        }
    }
}
