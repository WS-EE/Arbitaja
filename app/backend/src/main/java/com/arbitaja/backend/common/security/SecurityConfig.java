package com.arbitaja.backend.common.security;

import jakarta.servlet.http.HttpServletResponse;
import com.arbitaja.backend.common.config.AppEnvironment;
import com.arbitaja.backend.common.config.StartupSafetyChecks;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Application-wide HTTP security: session-based form login, remember-me, CORS and the
 * list of public paths.
 *
 * <p>Users are loaded through whatever {@link UserDetailsService} bean is present; PAM
 * provides it ({@code pam.adapter.in.security.PamUserDetailsService}). Authorization of
 * individual endpoints is done by each module's permission annotations and aspects, not
 * by Spring authorities.</p>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String DEV_FRONTEND_ORIGIN = "http://localhost:3000";

    @Value("${app.VITE_APP_BASE_URL}")
    private String frontendBaseUrl;

    @Value("${app.public-apis}")
    private String[] publicApis;

    /** Checked at startup: required and strong in production (spec 0018). */
    @Value("${app.REMEMBER_ME_KEY:}")
    private String configuredRememberMeKey;

    @Value("${app.environment:production}")
    private String environment;

    /** Same setting as the session cookie (spec 0021). */
    @Value("${server.servlet.session.cookie.secure:true}")
    private boolean secureCookies;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    /**
     * Every login session, so PAM can end a user's sessions when an administrator resets their
     * password, renames them or turns off their login (spec 0016).
     */
    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /** Tells the registry when sessions end, so it doesn't keep them forever. */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration corsConfig = new CorsConfiguration();
        corsConfig.setAllowedOrigins(List.of(toOrigin(frontendBaseUrl), DEV_FRONTEND_ORIGIN));
        corsConfig.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        corsConfig.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        corsConfig.setAllowCredentials(true);
        return request -> corsConfig;
    }

    @Bean
    public AuthenticationManager authenticationManager(
        HttpSecurity http,
        UserDetailsService userDetailsService,
        PasswordEncoder passwordEncoder,
        List<AuthenticationProvider> authenticationProviders
    ) throws Exception {
        AuthenticationManagerBuilder builder = http.getSharedObject(AuthenticationManagerBuilder.class);
        builder.userDetailsService(userDetailsService).passwordEncoder(passwordEncoder);
        // Other providers come from the modules, e.g. PAM's personal API key provider.
        authenticationProviders.forEach(builder::authenticationProvider);
        builder.parentAuthenticationManager(null);
        return builder.build();
    }

    /** A key authenticates one request. Keep browser cookies and session registration out of this chain. */
    @Bean
    @Order(1)
    public SecurityFilterChain apiKeyFilterChain(HttpSecurity http, AuthenticationManager authenticationManager)
        throws Exception {
        return http
            .securityMatcher(request -> ApiKeyAuthenticationFilter.requiredKind(request) != null)
            .authenticationManager(authenticationManager)
            .addFilterBefore(new ApiKeyAuthenticationFilter(authenticationManager, (response, message) ->
                writeError(response, HttpStatus.UNAUTHORIZED, "Unauthorized", message)),
                UsernamePasswordAuthenticationFilter.class)
            // A key is not a browser login. Even a stateless chain can rotate an existing cookie's ID.
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .sessionFixation(fixation -> fixation.none()))
            .requestCache(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(AbstractHttpConfigurer::disable)
            .anonymous(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
            .build();
    }

    @Bean
    public SecurityFilterChain filterChain(
        HttpSecurity http,
        AuthenticationManager authenticationManager,
        UserDetailsService userDetailsService,
        LoginThrottle loginThrottle,
        @Value("${springdoc.api-docs.path}") String apiDocsPath
    ) throws Exception {
        StartupSafetyChecks.assertApiDocsPathSafe(apiDocsPath);
        // Let Spring register this chain's remember-me provider and delegate password login
        // to the shared manager. Replacing the chain's manager would bypass that provider.
        http.getSharedObject(AuthenticationManagerBuilder.class).parentAuthenticationManager(authenticationManager);
        return http
            .addFilterBefore(new LoginLoggingFilter(), UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(new LoginThrottleFilter(loginThrottle, (response, message) ->
                writeError(response, HttpStatus.TOO_MANY_REQUESTS, "Too many requests", message)),
                UsernamePasswordAuthenticationFilter.class)
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                // Unlimited sessions per user; registering them lets PAM end them (spec 0016).
                .maximumSessions(-1)
                .sessionRegistry(sessionRegistry())
                .expiredSessionStrategy(event -> writeError(event.getResponse(), HttpStatus.UNAUTHORIZED,
                    "Unauthorized", "Your session was ended. Log in again.")))
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(publicApis).permitAll()
                .anyRequest().authenticated()
            )
            .anonymous(AbstractHttpConfigurer::disable)
            .formLogin(form -> form
                .loginProcessingUrl("/login-user")
                .usernameParameter("username")
                .passwordParameter("password")
                .successHandler((request, response, authentication) -> {
                    loginThrottle.recordSuccess(request.getParameter("username"), request.getRemoteAddr());
                    response.setStatus(HttpStatus.OK.value());
                    response.setContentType("application/json");
                    response.getWriter().write("{\"success\":true}");
                })
                .failureHandler((request, response, exception) -> {
                    loginThrottle.recordFailure(request.getParameter("username"), request.getRemoteAddr());
                    writeError(response, HttpStatus.UNAUTHORIZED, "Invalid username or password",
                        "Invalid username or password");
                })
            )
            // A JSON API: answer unauthenticated requests with 401 instead of redirecting to an
            // HTML login page (the browser would follow the redirect and the frontend would
            // receive a 200 HTML page in place of the expected JSON).
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint((request, response, exception) -> writeError(response,
                    HttpStatus.UNAUTHORIZED, "Unauthorized", "Authentication required"))
            )
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessHandler((request, response, authentication) ->
                    response.setStatus(HttpStatus.OK.value()))
            )
            .rememberMe(rememberMe -> rememberMe
                .userDetailsService(userDetailsService)
                .tokenValiditySeconds(30 * 5)
                .rememberMeCookieName("remember-me")
                .rememberMeParameter("rememberMe")
                .useSecureCookie(secureCookies)
                .key(StartupSafetyChecks.rememberMeKey(configuredRememberMeKey, AppEnvironment.parse(environment)))
            )
            .csrf(AbstractHttpConfigurer::disable)
            .build();
    }

    private static void writeError(HttpServletResponse response, HttpStatus status, String error, String message)
        throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"error\":\"" + error + "\",\"message\":\"" + message + "\"}");
    }

    /**
     * Browsers send the Origin header without a trailing slash, while
     * {@code VITE_APP_BASE_URL} is usually configured with one (e.g. {@code http://localhost/}).
     */
    static String toOrigin(String baseUrl) {
        if (baseUrl == null) {
            return null;
        }
        return baseUrl.replaceAll("/+$", "");
    }
}
