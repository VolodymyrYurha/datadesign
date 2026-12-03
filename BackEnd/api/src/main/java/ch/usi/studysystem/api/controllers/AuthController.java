package ch.usi.studysystem.api.controllers;

import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.infrastructure.security.AdminTokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Auth", description = "Admin login. Use the returned token as 'Authorization: Bearer <token>'.")
public class AuthController {

    private final AdminTokenService tokens;

    public AuthController(AdminTokenService tokens) {
        this.tokens = tokens;
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {
    }

    public record LoginResponse(String token, String tokenType, Instant expiresAt) {
    }

    @PostMapping("/login")
    @Operation(summary = "Log in as admin",
            description = "Returns a bearer token for /api/admin/**. Default credentials admin / admin "
                    + "(ADMIN_USERNAME / ADMIN_PASSWORD). 401 on wrong credentials.")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest req) {
        return tokens.login(req.username(), req.password())
                .map(t -> ResponseEntity.ok(ApiResponse.ok(new LoginResponse(t.token(), "Bearer", t.expiresAt()))))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(ApiResponse.fail("UNAUTHORIZED", "Invalid username or password")));
    }

    /**
     * The same login in the OAuth2 "password" grant format (RFC 6749 4.3): form fields in, {@code access_token} out,
     * no {@code ApiResponse} envelope. Scalar calls this itself when you log in under Authentication > oauth, then
     * sends the token on every request, so you never copy-paste it (like Swagger UI's "Authorize" in ASP.NET).
     */
    @PostMapping(value = "/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    @Operation(summary = "OAuth2 token (used by Scalar's login)",
            description = "OAuth2 password grant: `grant_type=password&username=admin&password=admin` as a form. "
                    + "Scalar calls it when you log in under Authentication > oauth; you don't need to call it "
                    + "yourself. `grant_type` defaults to `password`. Same token as /login.")
    public ResponseEntity<Map<String, Object>> token(
            @Parameter(description = "Always `password`", example = "password")
            @RequestParam(name = "grant_type", defaultValue = "password") String grantType,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String password) {
        if (!"password".equals(grantType)) {
            return oauthError(HttpStatus.BAD_REQUEST, "unsupported_grant_type");
        }
        if (username == null || password == null) {
            return oauthError(HttpStatus.BAD_REQUEST, "invalid_request");
        }
        return tokens.login(username, password)
                .map(t -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.<String, Object>of(
                        "access_token", t.token(),
                        "token_type", "Bearer",
                        "expires_in", Math.max(0, Duration.between(Instant.now(), t.expiresAt()).toSeconds()))))
                .orElseGet(() -> oauthError(HttpStatus.BAD_REQUEST, "invalid_grant"));
    }

    private static ResponseEntity<Map<String, Object>> oauthError(HttpStatus status, String error) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(Map.of("error", error));
    }
}
