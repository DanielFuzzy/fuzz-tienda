package com.cymbalvault.showroom.infrastructure;

import com.cymbalvault.showroom.application.ShopContact;
import com.cymbalvault.showroom.application.ShopPrivacy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ContactConfiguration {

  @Bean
  ShopContact shopContact(ContactProperties properties) {
    return properties.contact();
  }

  @Bean
  ShopPrivacy shopPrivacy(PrivacyProperties properties) {
    return properties.privacy();
  }
}
