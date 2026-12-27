package com.cymbalvault.showroom.infrastructure;

import com.cymbalvault.showroom.application.ShopContact;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ContactConfiguration {

  @Bean
  ShopContact shopContact(ContactProperties properties) {
    return properties.contact();
  }
}
