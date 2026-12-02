package br.com.giro.estoque;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

import java.nio.charset.StandardCharsets;

@Configuration
@EnableConfigurationProperties(SecurityConfig.Accounts.class)
class SecurityConfig {
    @ConfigurationProperties("giro.security")
    record Accounts(String managerName, String managerPassword, String operatorName, String operatorPassword) {}

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    InMemoryUserDetailsManager accounts(Accounts config, PasswordEncoder encoder) {
        return new InMemoryUserDetailsManager(
                account(config.managerName(), config.managerPassword(), "GERENTE", encoder),
                account(config.operatorName(), config.operatorPassword(), "OPERADOR", encoder));
    }

    private org.springframework.security.core.userdetails.UserDetails account(
            String name, String password, String role, PasswordEncoder encoder) {
        if (name.isBlank() || name.length() > 100 || !name.equals(name.strip()) ||
                password.isBlank() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("Configure o usuário e a senha de " + role + " nas variáveis de ambiente.");
        }
        return User.withUsername(name).password(encoder.encode(password)).roles(role).build();
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/csrf", "/api/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/products", "/api/suppliers", "/api/orders",
                                "/api/orders/*/issue", "/api/orders/*/cancel", "/api/movements/adjustments")
                        .hasRole("GERENTE")
                        .anyRequest().hasAnyRole("GERENTE", "OPERADOR"))
                .requestCache(cache -> cache.disable())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, ex) -> error(res, 401, "Entre para continuar."))
                        .accessDeniedHandler((req, res, ex) -> error(res, 403, "Ação sem permissão ou sessão expirada.")))
                .formLogin(login -> login.loginProcessingUrl("/api/login")
                        .successHandler((req, res, auth) -> res.setStatus(204))
                        .failureHandler((req, res, ex) -> error(res, 401, "Usuário ou senha inválidos.")))
                .logout(logout -> logout.logoutUrl("/api/logout")
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
                .build();
    }

    private static void error(HttpServletResponse response, int status, String message) throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
