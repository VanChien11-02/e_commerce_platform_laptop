package com.laptopstore.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.auth.api.SessionValidationApi;
import com.laptopstore.security.config.SpaCsrfHandler;
import com.laptopstore.security.handler.ApiAccessDeniedHandler;
import com.laptopstore.security.handler.ApiAuthenticationEntryPoint;
import com.laptopstore.security.jwt.SessionAuthenticationConverter;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;

@Configuration
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class SecurityConfig {
    @Bean
    CsrfTokenRepository csrfTokens() {
        return CookieCsrfTokenRepository.withHttpOnlyFalse();
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, ObjectMapper json, SessionValidationApi sessions,
                                    CsrfTokenRepository csrfTokens,
                                    @Value("${springdoc.api-docs.enabled:false}") boolean docs) throws Exception {
        var entry = new ApiAuthenticationEntryPoint(json);
        var denied = new ApiAccessDeniedHandler(json);
        var paths = PathPatternRequestMatcher.withDefaults();
        var recovery = new OrRequestMatcher(
                paths.matcher(HttpMethod.POST, "/api/v1/auth/forgot-password"),
                paths.matcher(HttpMethod.POST, "/api/v1/auth/verify-otp"),
                paths.matcher(HttpMethod.POST, "/api/v1/auth/reset-password"),
                paths.matcher(HttpMethod.POST, "/api/v1/newsletter/subscriptions"),
                paths.matcher("/api/ai/**"),
                paths.matcher("/api/v1/ai/**"));
        var bearer = new DefaultBearerTokenResolver();
        return http
            .logout(logout -> logout.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(e -> e.authenticationEntryPoint(entry).accessDeniedHandler(denied))
            .oauth2ResourceServer(server -> server.authenticationEntryPoint(entry).accessDeniedHandler(denied)
                    .bearerTokenResolver(request -> recovery.matches(request) ? null : bearer.resolve(request))
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(new SessionAuthenticationConverter(sessions))))
            .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens).csrfTokenRequestHandler(new SpaCsrfHandler())
                    // Stateless bearer checks keep the SPA cookie. AuthController rotates it on login/register.
                    .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())
                    .withObjectPostProcessor(new ObjectPostProcessor<CsrfFilter>() {
                        @Override
                        public <O extends CsrfFilter> O postProcess(O filter) {
                            // Resource Server normally exempts bearer requests. SPA writes always require CSRF.
                            filter.setRequireCsrfProtectionMatcher(CsrfFilter.DEFAULT_CSRF_MATCHER);
                            return filter;
                        }
                    }))
            .authorizeHttpRequests(auth -> {
                if (docs) auth.requestMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**",
                        "/v3/api-docs", "/v3/api-docs/**").permitAll();
                auth.requestMatchers(HttpMethod.GET, "/api/v1/health").permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/products", "/api/v1/products/{slug}",
                            "/api/v1/products/{productId}/reviews",
                            "/api/v1/products/{productId}/reviews/summary",
                            "/api/v1/catalog/metadata").permitAll()
                    .requestMatchers(recovery).permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/register",
                            "/api/v1/auth/refresh", "/api/v1/auth/logout").permitAll()
                    .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                    .requestMatchers("/api/v1/cart/**", "/api/v1/vouchers/**", "/api/v1/checkout/**",
                            "/api/v1/orders/**", "/api/v1/payments/**", "/api/v1/warranties/**",
                            "/api/v1/reviews/**").hasRole("CUSTOMER")
                    .anyRequest().authenticated();
            })
            .build();
    }
}
