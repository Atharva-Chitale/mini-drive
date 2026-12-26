package com.minidrive;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(requests -> requests
                .requestMatchers("/api/signup", "/api/demo", "/api/csrf").permitAll()
                .requestMatchers("/api/**").authenticated()
                .anyRequest().permitAll());

        http.formLogin(login -> login
                .loginPage("/login.html")
                .loginProcessingUrl("/api/login")
                .usernameParameter("email")
                .successHandler((request, response, user) -> response.setStatus(204))
                .failureHandler((request, response, error) -> response.setStatus(401)));

        http.logout(logout -> logout
                .logoutUrl("/api/logout")
                .logoutSuccessHandler((request, response, user) -> response.setStatus(204)));

        // Without this, a logged-out API request would be redirected to the login page.
        http.exceptionHandling(errors -> errors
                .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));

        http.csrf(csrf -> csrf.spa());

        return http.build();
    }
}
