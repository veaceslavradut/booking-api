package dev.radut.booking.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Emails are sent asynchronously on Spring Boot's {@code applicationTaskExecutor}, so a slow SMTP
 * server never delays an API response.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NotificationProperties.class)
@EnableAsync
public class NotificationConfig {}
