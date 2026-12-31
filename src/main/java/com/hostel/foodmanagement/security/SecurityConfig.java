package com.hostel.foodmanagement.security;

import com.hostel.foodmanagement.service.AccountService;
import com.hostel.foodmanagement.service.PushSettings;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationFilter;

@Configuration
public class SecurityConfig {
    @Bean
    PasswordEncoder encoder() {
        return new BCryptPasswordEncoder(12);
    }

    public static String home(Authentication auth) {
        String role = auth.getAuthorities().iterator().next().getAuthority().substring(5);
        return "/" + role.toLowerCase(Locale.ROOT) + "/dashboard";
    }

    @Bean
    SecurityFilterChain application(HttpSecurity http, AccountService accounts, PushSettings push,
                                    @Value("${HOSTEL_REMEMBER_KEY:}") String key) throws Exception {
        if (!key.isBlank() && key.length() < 32) throw new IllegalArgumentException("Remember key too short");
        var denied = new AccessDeniedHandlerImpl();
        http.exceptionHandling(errors -> errors.accessDeniedHandler((request, response, error) -> {
            // A form opened before a restart or session timeout carries an obsolete token.
            if (error instanceof CsrfException && "POST".equals(request.getMethod())
                    && "/login".equals(request.getRequestURI())
                    && org.springframework.util.StringUtils.hasText(request.getParameter("_csrf"))) {
                response.sendRedirect("/login?expired");
                return;
            }
            denied.handle(request, response, error);
        })).authorizeHttpRequests(routes -> routes
                .requestMatchers("/login", "/css/**", "/images/**", "/vendor/**", "/js/**", "/error","/firebase-messaging-sw.js").permitAll()
                .requestMatchers("/student/**", "/api/student/**").hasRole("STUDENT")
                .requestMatchers("/staff/**", "/api/staff/**").hasRole("STAFF")
                .requestMatchers("/admin/**", "/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/", "/profile", "/profile/password","/notifications","/notifications/**").authenticated()
                .anyRequest().denyAll())
            .formLogin(form -> form.loginPage("/login")
                .successHandler((request, response, auth) -> {
                    accounts.signedIn(auth.getName());
                    response.sendRedirect(accounts.find(auth.getName()).orElseThrow().isPasswordChangeRequired()
                            ? "/profile" : home(auth));
                })
                .failureHandler((request, response, error) -> {
                    accounts.failed(request.getParameter("username"));
                    response.sendRedirect("/login?error");
                }))
            .rememberMe(remember -> remember.userDetailsService(accounts)
                .key(key.isBlank() ? UUID.randomUUID().toString() : key)
                .tokenValiditySeconds(604800))
            .logout(out -> out.logoutSuccessUrl("/login?logout").deleteCookies("JSESSIONID"))
            .sessionManagement(session -> session.sessionFixation(fix -> fix.changeSessionId()))
            .headers(headers -> headers.contentSecurityPolicy(policy -> policy.policyDirectives(
                    "default-src 'self'; img-src 'self' blob:; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'"
                    +(push.enabled()?"; connect-src 'self' https://firebaseinstallations.googleapis.com https://fcmregistrations.googleapis.com":""))));

        // Check live permissions even when the browser still has a valid session.
        http.addFilterAfter((request, response, chain) -> {
            var req = (jakarta.servlet.http.HttpServletRequest) request;
            var res = (jakarta.servlet.http.HttpServletResponse) response;
            var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            String path = req.getServletPath();
            if (auth != null && auth.isAuthenticated() && !path.matches("/(css|images|vendor|js)/.*")) {
                var current = accounts.find(auth.getName());
                if (current.isEmpty() || !(auth.getPrincipal() instanceof PortalUser user) || !user.matches(current.get())) {
                    new SecurityContextLogoutHandler().logout(req, res, auth);
                    res.sendRedirect("/login?error");
                    return;
                }
                if (current.get().isPasswordChangeRequired()
                        && !("/profile".equals(req.getRequestURI()) && "GET".equals(req.getMethod()))
                        && !"/profile/password".equals(req.getRequestURI()) && !"/error".equals(req.getRequestURI())) {
                    res.sendRedirect("/profile");
                    return;
                }
                req.setAttribute("account", current.get());
            }
            chain.doFilter(request, response);
        }, RememberMeAuthenticationFilter.class);
        return http.build();
    }
}
