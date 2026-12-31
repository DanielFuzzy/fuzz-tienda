package com.cymbalvault.access;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.cymbalvault.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Walks every address of every controller, so that a new one can't be open to clients. */
@IntegrationTest
class PrivateAddressesIT {

  /** What a client may use: the shop, their own account and the ways in. */
  private static final Set<String> FOR_CLIENTS =
      Set.of(
          "/api/showroom/",
          "/api/me",
          "/api/auth/",
          // Signed by Resend instead of a session.
          "/api/mail/received",
          // Signed by Stripe.
          "/api/payments/stripe/webhook");

  @Autowired MockMvc mvc;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping mappings;

  private record Address(HttpMethod method, String path) {}

  @Test
  @WithMockUser(roles = "CLIENT")
  void clientIsRefusedEverythingButTheShopAndTheirAccount() throws Exception {
    List<Address> refused = new ArrayList<>();
    List<Address> open = new ArrayList<>();
    for (Address address : addresses()) {
      int status =
          mvc.perform(request(address.method(), address.path()).with(csrfCookie()))
              .andReturn()
              .getResponse()
              .getStatus();
      (status == 403 ? refused : open).add(address);
    }
    assertThat(open).isEmpty();
    assertThat(refused).hasSizeGreaterThan(50);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void adminIsRefusedTheAdminsPage() throws Exception {
    for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST)) {
      assertThat(
              mvc.perform(request(method, "/api/admins").with(csrfCookie()))
                  .andReturn()
                  .getResponse()
                  .getStatus())
          .isEqualTo(403);
    }
  }

  private List<Address> addresses() {
    List<Address> addresses = new ArrayList<>();
    for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
      Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
      for (String pattern : info.getPatternValues()) {
        if (!pattern.startsWith("/api/")
            || FOR_CLIENTS.stream().anyMatch(pattern::startsWith)
            || pattern.startsWith("/api/showroom")) {
          continue;
        }
        String path = pattern.replaceAll("\\{[^}]*}", "00000000-0000-0000-0000-000000000001");
        for (RequestMethod method : methods.isEmpty() ? Set.of(RequestMethod.GET) : methods) {
          addresses.add(new Address(HttpMethod.valueOf(method.name()), path));
        }
      }
    }
    return addresses;
  }
}
