package top.itfswl.sevendg.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import top.itfswl.sevendg.security.JwtAuthenticationFilter;

import java.util.List;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .cors(cors -> {})
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(registry -> registry
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/wechat/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/wechat/phone-login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/site-content").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/site-content/assets/**").permitAll()
                        .requestMatchers("/api/settings/seven-day-routes", "/api/settings/seven-day-routes/**").hasRole("ADMIN")
                        .requestMatchers("/api/settings/site-assets/**").hasRole("ADMIN")
                        .requestMatchers("/api/grades/comparison/**", "/api/grades/comparison").hasAuthority("FEATURE_GROUP_ANALYSIS")
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/settings/seven-day-status").hasAnyAuthority("FEATURE_SCORE_SYNC", "FEATURE_QUESTION_SCORES", "FEATURE_SETTINGS")
                        .requestMatchers(HttpMethod.GET, "/api/settings/operation-logs/**").hasAnyAuthority("FEATURE_SCORE_SYNC", "FEATURE_GRADE_NOTIFY", "FEATURE_GRADE_PUBLISH", "FEATURE_SETTINGS")
                        .requestMatchers(HttpMethod.GET, "/api/settings/ai-provider-configs", "/api/settings/ai-review-config").hasAnyAuthority("FEATURE_AI_REVIEW", "FEATURE_AI_ANALYSIS", "FEATURE_SETTINGS")
                        .requestMatchers(HttpMethod.POST, "/api/settings/ai-review-config").hasAuthority("FEATURE_SETTINGS")
                        .requestMatchers("/api/settings/ai-review/**", "/api/settings/ai-review-tasks/**", "/api/settings/review-accounts").hasAuthority("FEATURE_AI_REVIEW")
                        .requestMatchers("/api/settings/seven-day-sync-tasks/**", "/api/settings/seven-day-sync-tasks").hasAuthority("FEATURE_SCORE_SYNC")
                        .requestMatchers(HttpMethod.POST, "/api/settings/seven-day-sync").hasAuthority("FEATURE_SCORE_SYNC")
                        .requestMatchers(HttpMethod.POST, "/api/settings/seven-day-question-scores", "/api/settings/seven-day-paper-images").hasAuthority("FEATURE_QUESTION_SCORES")
                        .requestMatchers("/api/settings/**").hasAuthority("FEATURE_SETTINGS")
                        .requestMatchers("/api/ai-analysis/**").hasAuthority("FEATURE_AI_ANALYSIS")
                        .requestMatchers("/api/group-analysis/**").hasAuthority("FEATURE_GROUP_ANALYSIS")
                        .requestMatchers(HttpMethod.POST, "/api/discipline/records").hasAuthority("FEATURE_DISCIPLINE_MANAGE")
                        .requestMatchers(HttpMethod.PUT, "/api/discipline/records/**").hasAuthority("FEATURE_DISCIPLINE_MANAGE")
                        .requestMatchers(HttpMethod.DELETE, "/api/discipline/records/**").hasAuthority("FEATURE_DISCIPLINE_MANAGE")
                        .requestMatchers("/api/discipline/**").hasAuthority("FEATURE_DISCIPLINE_VIEW")
                        .requestMatchers(HttpMethod.GET, "/api/users/students", "/api/users/classes").hasAnyRole("ADMIN", "DIRECTOR", "TEACHER")
                        .requestMatchers(HttpMethod.POST, "/api/users/students/import").hasAnyRole("ADMIN", "DIRECTOR", "TEACHER")
                        .requestMatchers("/api/users/**").hasRole("ADMIN")
                        .requestMatchers("/api/auth/change-password").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/grades/notifications/publish").hasAuthority("FEATURE_GRADE_NOTIFY")
                        .requestMatchers(HttpMethod.POST, "/api/grades/publications").hasAuthority("FEATURE_GRADE_PUBLISH")
                        .requestMatchers(HttpMethod.DELETE, "/api/grades/publications/**").hasAuthority("FEATURE_GRADE_PUBLISH")
                        .requestMatchers("/api/grades/**").hasAuthority("FEATURE_GRADE_VIEW")
                        .anyRequest().authenticated())
                .httpBasic(httpBasic -> httpBasic.disable())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.domain.public-base-url:}") String publicBaseUrl) {
        CorsConfiguration configuration = new CorsConfiguration();
        if (!publicBaseUrl.isBlank()) {
            configuration.setAllowedOrigins(List.of(publicBaseUrl.trim()));
        }
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("Authorization"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
