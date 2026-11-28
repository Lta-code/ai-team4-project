package io.github.ltacode.aichatbot.session;

import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("(local | test) & !migration")
public class GuestAuthenticationService {
    private final GuestTokenService tokens;

    public GuestAuthenticationService(GuestTokenService tokens) {
        this.tokens = tokens;
    }

    public Authentication authenticate(String token) {
        var validation = tokens.validateWithStatus(token);
        return new Authentication(validation.sessionId().map(GuestPrincipal::new), validation.expired());
    }

    public record Authentication(Optional<GuestPrincipal> principal, boolean expired) { }
}
