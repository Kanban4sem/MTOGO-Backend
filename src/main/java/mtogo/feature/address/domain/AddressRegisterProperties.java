package mtogo.feature.address.domain;

import java.time.Duration;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

/**
 * Where and how the backend reaches the address register. Without an API key
 * the register check is off.
 */
@Validated
@ConfigurationProperties(prefix = "app.address-register")
public record AddressRegisterProperties(String apiKey, @NotBlank String baseUrl, @NotNull Duration timeout)
{
    public boolean hasApiKey()
    {
        return StringUtils.hasText(apiKey);
    }

    // The key must never reach a log line, and Spring logs bound properties on
    // some failures.
    @Override
    public String toString()
    {
        return "AddressRegisterProperties[apiKey=%s, baseUrl=%s, timeout=%s]".formatted(hasApiKey() ? "***" : "",
                baseUrl, timeout);
    }
}
