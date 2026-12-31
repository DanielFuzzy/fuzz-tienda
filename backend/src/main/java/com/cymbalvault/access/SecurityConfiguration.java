package com.cymbalvault.access;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Session-cookie authentication for clients and admins (ADR 0058). The files of the web application
 * are public, as is whatever is listed here. A client may only use the shop and their own account.
 * All other data is below /api and only for admins, and the admins themselves are only for the
 * owner.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

  static final String LOGIN = "/api/auth/login";
  static final String SIGN_UP = "/api/auth/signup";
  static final String GOOGLE = "/api/auth/google";
  static final String CONFIRM = "/api/auth/confirm";
  static final String FORGOT = "/api/auth/password/forgot";
  static final String RESET = "/api/auth/password/reset";
  static final String CHANGE_PASSWORD = "/api/me/password";

  /** Limited by {@link SignInLimitFilter}. */
  static final Set<String> WAYS_IN = Set.of(LOGIN, SIGN_UP, GOOGLE, FORGOT, RESET, CHANGE_PASSWORD);

  /** Count even when they work, because they always seem to, and may send an email. */
  static final Set<String> ALWAYS_COUNTED = Set.of(FORGOT);

  /** Google's button: its script, its styles, its frame and the calls it makes. */
  private static final String GOOGLE_BUTTON = "https://accounts.google.com/gsi/";

  /** For the service that receives emails. It has no session and signs what it sends instead. */
  private static final String RECEIVED_MAIL = "/api/mail/received";

  /** For Stripe, which has no session either and signs what it sends. */
  private static final String PAYMENTS = "/api/payments/stripe/webhook";

  /** The collection as visitors see it. Only for reading, and only what is public anyway. */
  private static final String SHOWROOM = "/api/showroom/**";

  /** The only thing that visitors can do there: take a gift that they have found. */
  private static final String GIFT_FOUND = "/api/showroom/gifts/*/discover";

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      AccountSessions sessions,
      SignInAttempts attempts,
      @Value("${cymbal-vault.client-address-header:}") String addressHeader,
      FileOrigins fileOrigins,
      AccountProperties accounts)
      throws Exception {
    return http.authorizeHttpRequests(requests ->
            requests
                .requestMatchers(
                    "/actuator/health/**", "/api/auth/session", "/api/auth/providers", "/error")
                .permitAll()
                .requestMatchers(HttpMethod.POST, SIGN_UP, GOOGLE, CONFIRM, FORGOT, RESET)
                .permitAll()
                .requestMatchers(HttpMethod.POST, RECEIVED_MAIL, PAYMENTS)
                .permitAll()
                .requestMatchers(HttpMethod.GET, SHOWROOM)
                .permitAll()
                .requestMatchers(HttpMethod.POST, GIFT_FOUND)
                .permitAll()
                .requestMatchers("/api/me", "/api/me/**")
                .authenticated()
                .requestMatchers("/api/admins", "/api/admins/**")
                .hasRole("OWNER")
                .requestMatchers("/api/**", "/actuator/**", "/v3/**", "/swagger-ui/**")
                .hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/**")
                .permitAll()
                .requestMatchers(HttpMethod.HEAD, "/**")
                .permitAll()
                .anyRequest()
                .hasRole("ADMIN"))
        .csrf(csrf -> csrf.spa().ignoringRequestMatchers(RECEIVED_MAIL, PAYMENTS))
        .securityContext(context -> context.securityContextRepository(sessions))
        .addFilterBefore(
            new SignInLimitFilter(attempts, addressHeader),
            UsernamePasswordAuthenticationFilter.class)
        .headers(headers ->
            headers
                .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(false))
                .contentSecurityPolicy(policy ->
                    policy.policyDirectives(policy(fileOrigins, accounts.googleEnabled())))
                // Google's button needs to know which site it is on.
                .referrerPolicy(referrer ->
                    referrer.policy(
                        accounts.googleEnabled()
                            ? ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN
                            : ReferrerPolicy.SAME_ORIGIN))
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

  /**
   * Pictures and recordings come straight from the bucket, and uploads go straight to it. Google's
   * button is allowed only while signing in with Google is on.
   */
  static String policy(FileOrigins fileOrigins, boolean google) {
    String files = String.join(" ", fileOrigins.all());
    String button = google ? " " + GOOGLE_BUTTON : "";
    List<String> directives =
        new ArrayList<>(
            List.of(
                "default-src 'none'",
                "script-src 'self'" + (google ? " " + GOOGLE_BUTTON + "client" : ""),
                // Angular adds the styles of its components while running.
                "style-src 'self' 'unsafe-inline'" + (google ? " " + GOOGLE_BUTTON + "style" : ""),
                "font-src 'self'",
                "img-src 'self' blob: data: " + files + " " + EBAY_PICTURES,
                "media-src 'self' blob: " + files,
                "connect-src 'self' " + files + button,
                "base-uri 'self'",
                "form-action 'self'",
                "frame-ancestors 'none'"));
    if (google) {
      directives.add("frame-src" + button);
    }
    return String.join("; ", directives);
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }
}
