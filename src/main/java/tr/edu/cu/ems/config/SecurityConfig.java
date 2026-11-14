package tr.edu.cu.ems.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, org.springframework.security.core.userdetails.UserDetailsService users) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/login.html", "/auth.js", "/ems.css", "/api/csrf", "/error").permitAll()
                .anyRequest().authenticated())
            .requestCache(cache -> cache.disable())
            .formLogin(form -> form.loginPage("/login.html").loginProcessingUrl("/login")
                .successHandler((req, res, auth) -> json(res, 200, "{\"ok\":true}"))
                .failureHandler((req, res, error) -> json(res, 401,
                    "{\"error\":\"E-posta veya parola hatalı ya da hesap aktif değil.\"}")))
            .logout(logout -> logout.logoutUrl("/logout").invalidateHttpSession(true)
                .deleteCookies("JSESSIONID")
                .logoutSuccessHandler((req, res, auth) -> json(res, 200, "{\"ok\":true}")))
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((req, res, error) -> {
                    if (req.getRequestURI().startsWith("/api/")) json(res, 401,
                        "{\"error\":\"Oturumunuz sona erdi. Lütfen giriş yapın.\"}");
                    else new LoginUrlAuthenticationEntryPoint("/login.html").commence(req, res, error);
                })
                .accessDeniedHandler((req, res, error) -> json(res, 403,
                    "{\"error\":\"Bu işlem için yetkiniz yok veya güvenlik doğrulaması geçersiz. Sayfayı yenileyin.\"}")));
        http.addFilterBefore(new tr.edu.cu.ems.security.SessionRefreshFilter(users),
                org.springframework.security.web.access.intercept.AuthorizationFilter.class);
        // CSRF varsayılan olarak açık; /api/csrf oturuma bağlı maskelenmiş token sağlar.
        return http.build();
    }

    private static void json(jakarta.servlet.http.HttpServletResponse res, int status, String body)
            throws java.io.IOException {
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write(body);
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
