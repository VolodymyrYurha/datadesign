package ch.usi.studysystem.api.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.Scopes;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI metadata. The spec is served at /v3/api-docs and rendered by Scalar at /scalar. */
@Configuration
public class OpenApiConfig {

    /** OAuth2 password flow: Scalar logs in by itself (POST /api/auth/token) and sends the token for you. */
    public static final String OAUTH_SCHEME = "oauth";

    @Bean
    OpenAPI studySystemOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("USI Study System API")
                        .version("0.1.0")
                        .description("Polyglot backend over Neo4j, MongoDB and Elasticsearch. "
                                + "Read endpoints are public. Endpoints under /api/admin need a login token: under "
                                + "Authentication pick oauth, enter admin / admin and click Authorize; Scalar "
                                + "fetches the token and sends it on every call."))
                .components(new Components()
                        .addSecuritySchemes(OAUTH_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .description("Log in with the admin user (default admin / admin)")
                                .flows(new OAuthFlows().password(new OAuthFlow()
                                        .tokenUrl("/api/auth/token")
                                        .scopes(new Scopes())))));
    }
}
