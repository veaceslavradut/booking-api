package dev.radut.booking.config;

import dev.radut.booking.assistant.AiIntentParser;
import dev.radut.booking.assistant.RuleBasedIntentParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

/**
 * The booking assistant always has the rule-based parser. The AI parser is added only when {@code
 * ANTHROPIC_API_KEY} is set, so the endpoint works (with simpler understanding) without a paid key.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AssistantProperties.class)
public class AssistantConfig {

  private static final Logger LOG = LoggerFactory.getLogger(AssistantConfig.class);

  @Bean
  RuleBasedIntentParser ruleBasedIntentParser() {
    return new RuleBasedIntentParser();
  }

  @Bean
  @Conditional(AnthropicKeyPresent.class)
  AiIntentParser aiIntentParser(
      ChatModel chatModel,
      @Value("${spring.ai.anthropic.chat.model:claude-opus-5-5}") String model) {
    LOG.info("Booking assistant uses Claude ({}) with the rule-based parser as fallback", model);
    return new AiIntentParser(chatModel, model);
  }

  /** True when an Anthropic API key is configured. */
  static class AnthropicKeyPresent implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
      return StringUtils.hasText(
          context.getEnvironment().getProperty("spring.ai.anthropic.api-key"));
    }
  }
}
