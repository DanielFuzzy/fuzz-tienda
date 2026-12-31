package com.cymbalvault.marketwatch.infrastructure.ebay;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EbayProperties.class)
class EbayConfiguration {}
