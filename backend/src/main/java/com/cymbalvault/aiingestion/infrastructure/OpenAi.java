package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.errors.BadRequestException;
import com.openai.errors.NotFoundException;
import com.openai.errors.PermissionDeniedException;
import com.openai.errors.RateLimitException;
import com.openai.errors.UnauthorizedException;
import com.openai.errors.UnprocessableEntityException;
import java.time.Duration;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What every use of OpenAI has in common: the account, and what its refusals mean. */
final class OpenAi {

  private static final Logger log = LoggerFactory.getLogger(OpenAi.class);

  /** They share status 429 with "too many requests", but waiting does not help. */
  private static final Set<String> NO_CREDIT =
      Set.of(
          "insufficient_quota",
          "credit_balance_exhausted",
          "organization_spend_limit_exceeded",
          "project_spend_limit_exceeded",
          "api_key_spend_limit_exceeded",
          "organization_usage_limit_exceeded");

  private OpenAi() {}

  static OpenAIClient connect(AiProperties properties, Duration timeout) {
    var builder =
        OpenAIOkHttpClient.builder()
            .apiKey(properties.apiKey().strip())
            .timeout(timeout)
            .maxRetries(1);
    if (properties.url() != null) {
      builder.baseUrl(properties.url().toString());
    }
    return builder.build();
  }

  /** Only failures that waiting can fix leave this method as they are. */
  static <T> T call(Supplier<T> request) {
    try {
      return request.get();
    } catch (UnauthorizedException | PermissionDeniedException exception) {
      log.warn("OpenAI refused the API key: {}", exception.getMessage());
      throw new AnalysisImpossibleException(
          "OpenAI did not accept the API key. Check the setup of the vault");
    } catch (RateLimitException exception) {
      if (NO_CREDIT.contains(exception.code().orElse(""))
          || NO_CREDIT.contains(exception.type().orElse(""))) {
        log.warn("OpenAI reports a billing problem: {}", exception.getMessage());
        throw new AnalysisImpossibleException(
            "The account with OpenAI has no credit left or reached its limit. Check it at OpenAI");
      }
      throw exception;
    } catch (BadRequestException | NotFoundException | UnprocessableEntityException exception) {
      log.warn("OpenAI rejected the request: {}", exception.getMessage());
      throw new AnalysisImpossibleException(
          "OpenAI could not work with this request. The log of the vault says why");
    }
  }
}
