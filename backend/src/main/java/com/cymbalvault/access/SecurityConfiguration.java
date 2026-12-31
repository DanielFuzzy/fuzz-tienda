package com.cymbalvault.access;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Session-cookie authentication for one owner. The files of the web application are public, as is
 * whatever is listed here. All other data is below /api and needs a sign-in.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

  private static final Logger log = LoggerFactory.getLogger(SecurityConfiguration.class);

  static final String LOGIN = "/api/auth/login";

  /** For the service that receives emails. It has no session and signs what it sends instead. */
  private static final String RECEIVED_MAIL = "/api/mail/received";

  /** The collection as visitors see it. Only for reading, and only what is public anyway. */
  private static final String SHOWROOM = "/api/showroom/**";

  /** The only thing that visitors can do there: take a gift that they have found. */
  private static final String GIFT_FOUND = "/api/showroom/gifts/*/discover";

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      OwnerSessions sessions,
      SignInAttempts attempts,
      @Value("${cymbal-vault.client-address-header:}") String addressHeader,
      FileOrigins fileOrigins)
      throws Exception {
    return http.authorizeHttpRequests(requests ->
            requests
                .requestMatchers("/actuator/health/**", "/api/auth/session", "/error")
                .permitAll()
                .requestMatchers(HttpMethod.POST, RECEIVED_MAIL)
                .permitAll()
                .requestMatchers(HttpMethod.GET, SHOWROOM)
                .permitAll()
                .requestMatchers(HttpMethod.POST, GIFT_FOUND)
                .permitAll()
                .requestMatchers("/api/**", "/actuator/**", "/v3/**", "/swagger-ui/**")
                .authenticated()
                .requestMatchers(HttpMethod.GET, "/**")
                .permitAll()
                .requestMatchers(HttpMethod.HEAD, "/**")
                .permitAll()
                .anyRequest()
                .authenticated())
        .csrf(csrf -> csrf.spa().ignoringRequestMatchers(RECEIVED_MAIL))
        .securityContext(context -> context.securityContextRepository(sessions))
        .addFilterBefore(
            new SignInLimitFilter(attempts, addressHeader),
            UsernamePasswordAuthenticationFilter.class)
        .headers(headers ->
            headers
                .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(false))
                .contentSecurityPolicy(policy -> policy.policyDirectives(policy(fileOrigins)))
                .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN))
                .permissionsPolicyHeader(permissions ->
                    permissions.policy(
                        "camera=(self), microphone=(self), geolocation=(), payment=()")))
        .formLogin(login ->
            login
                .loginProcessingUrl(LOGIN)
                .successHandler((_, response, _) -> response.setStatus(204))
                .failureHandler((_, response, _) -> response.setStatus(401)))
        .logout(logout ->
            logout
                .logoutUrl("/api/auth/logout")
                .logoutSuccessHandler(
                    new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
        .exceptionHandling(errors ->
            errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
        .requestCache(cache -> cache.disable())
        .build();
  }

  /**
   * Finds of Gear Scout are shown with eBay's own pictures, which may not be copied (ADR 0056).
   * Pictures only: nothing else may come from there or go there.
   */
  private static final String EBAY_PICTURES = "https://i.ebayimg.com";

  /** Pictures and recordings come straight from the bucket, and uploads go straight to it. */
  private static String policy(FileOrigins fileOrigins) {
    String files = String.join(" ", fileOrigins.all());
    return String.join(
        "; ",
        "default-src 'none'",
        "script-src 'self'",
        // Angular adds the styles of its components while running.
        "style-src 'self' 'unsafe-inline'",
        "font-src 'self'",
        "img-src 'self' blob: data: " + files + " " + EBAY_PICTURES,
        "media-src 'self' blob: " + files,
        "connect-src 'self' " + files,
        "base-uri 'self'",
        "form-action 'self'",
        "frame-ancestors 'none'");
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  UserDetailsService ownerAccount(OwnerProperties owner) {
    if (!owner.hasPassword()) {
      log.warn(
          "The vault is locked: nobody can sign in until CYMBAL_OWNER_PASSWORD_HASH is set, see"
              + " docs/deployment.md");
      return new InMemoryUserDetailsManager();
    }
    return new InMemoryUserDetailsManager(
        User.withUsername(owner.username()).password(owner.passwordHash()).roles("OWNER").build());
  }
}
