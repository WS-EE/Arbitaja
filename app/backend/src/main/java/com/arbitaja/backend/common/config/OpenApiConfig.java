package com.arbitaja.backend.common.config;

import com.arbitaja.backend.common.web.ErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * OpenAPI document settings. The frontend generates its TypeScript API types from this
 * document ({@code npm run generate:api}), so schema names here are part of the contract.
 */
@Configuration
public class OpenApiConfig {

    private static final String ERROR_RESPONSE_SCHEMA = "ErrorResponse";

    @Value("${app.BASE_URL}")
    private String baseUrl;

    @Value("${app.BASE_PATH}")
    private String basePath;

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
            .info(new Info().title("Arbitaja API").version("1.0"))
            .addServersItem(new Server().url(baseUrl + basePath))
            .components(new Components()
                .addSecuritySchemes("basicAuth", new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("basic"))
                .addSecuritySchemes("apiKeyAuth", new SecurityScheme()
                    .type(SecurityScheme.Type.APIKEY)
                    .in(SecurityScheme.In.HEADER)
                    .name("X-API-KEY")))
            .addSecurityItem(new SecurityRequirement().addList("basicAuth"));
    }

    /**
     * Always publishes the shared {@link ErrorResponse} schema (no controller returns it
     * directly, the module exception handlers do).
     */
    @Bean
    public OpenApiCustomizer errorResponseSchemaCustomizer() {
        return openApi -> {
            if (openApi.getComponents() == null) {
                openApi.setComponents(new Components());
            }
            ModelConverters.getInstance()
                .readAllAsResolvedSchema(ErrorResponse.class)
                .referencedSchemas
                .forEach(openApi.getComponents()::addSchemas);
        };
    }

    /**
     * Documents the Spring Security form-login and logout endpoints, which have no controller.
     */
    @Bean
    public OpenApiCustomizer loginFormCustomizer() {
        return openApi -> {
            if (openApi.getPaths() == null) {
                openApi.setPaths(new Paths());
            }

            Operation loginOperation = new Operation()
                .summary("Authenticate with username/password")
                .description("Spring Security form login endpoint. Submit as application/x-www-form-urlencoded with username, password, and optional rememberMe.")
                .security(List.of())
                .requestBody(new RequestBody()
                    .required(true)
                    .content(new Content().addMediaType("application/x-www-form-urlencoded",
                        new MediaType().schema(new ObjectSchema()
                            .addProperty("username", new Schema<>().type("string"))
                            .addProperty("password", new Schema<>().type("string").format("password"))
                            .addProperty("rememberMe", new Schema<>().type("boolean"))
                            .addRequiredItem("username")
                            .addRequiredItem("password")))))
                .responses(new ApiResponses()
                    .addApiResponse("200", new ApiResponse().description("Login successful"))
                    .addApiResponse("401", new ApiResponse()
                        .description("Invalid credentials")
                        .content(new Content().addMediaType("application/json",
                            new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + ERROR_RESPONSE_SCHEMA))))));

            Operation logoutOperation = new Operation()
                .summary("Log out")
                .description("Invalidates the current session.")
                .responses(new ApiResponses()
                    .addApiResponse("200", new ApiResponse().description("Logout successful")));

            openApi.getPaths().addPathItem("/login-user", new PathItem().post(loginOperation));
            openApi.getPaths().addPathItem("/logout", new PathItem().post(logoutOperation));
        };
    }
}
