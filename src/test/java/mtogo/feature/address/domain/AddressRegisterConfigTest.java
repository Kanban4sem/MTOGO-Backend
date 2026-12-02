package mtogo.feature.address.domain;

import static mtogo.testsupport.CauseUtil.causeNames;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.support.ResourcePropertySource;

@ExtendWith(OutputCaptureExtension.class)
class AddressRegisterConfigTest
{
    // Binds application.properties without Spring Boot's config data loading, so
    // neither a local .env file nor the developer's own environment variables can
    // change the result.
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withInitializer(context -> isolateFromEnvironment(context.getEnvironment().getPropertySources()))
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(AddressRegisterConfiguration.class);

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/address/address-register-config/address-register-key.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Address register key - the register check is on only with a key, and the key is never logged")
    void keyTurnsRegisterCheckOn(String apiKey, String expected, String reason, CapturedOutput output)
    {
        // withPropertyValues trims values, which would hide the blank key.
        ApplicationContextRunner runner = apiKey == null
                ? contextRunner
                : contextRunner.withInitializer(context -> context.getEnvironment().getPropertySources()
                        .addFirst(new MapPropertySource("key", Map.of("ADDRESS_REGISTER_API_KEY", apiKey))));

        runner.run(context -> {
            IAddressRegister register = context.getBean(IAddressRegister.class);
            assertThat(register.getClass().getSimpleName(), is(expected));
            assertThat(context.getBean(AddressRegisterProperties.class).toString(),
                    not(containsString("live-key-123")));
        });
        boolean isOff = expected.equals(SwitchedOffAddressRegister.class.getSimpleName());
        assertThat(output.getAll(),
                isOff
                        ? containsString(AddressRegisterConfig.REGISTER_OFF_MESSAGE)
                        : not(containsString(AddressRegisterConfig.REGISTER_OFF_MESSAGE)));
        assertThat(output.getAll(), not(containsString("live-key-123")));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/address/address-register-config/address-register-properties.csv", numLinesToSkip = 1)
    @DisplayName("Address register properties - bind the base URL and the timeout, and stop the backend without them")
    void propertiesBindOrStopStartup(String property, String value, String expected, String reason)
    {
        // withPropertyValues trims values, which would hide the blank base URL.
        ApplicationContextRunner runner = contextRunner
                .withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
                        new MapPropertySource("property", Map.of("app.address-register." + property, value))));

        runner.run(context -> {
            if (context.getStartupFailure() != null)
            {
                assertThat(causeNames(context.getStartupFailure()), hasItem(expected));
                return;
            }
            AddressRegisterProperties properties = context.getBean(AddressRegisterProperties.class);
            Object bound = property.equals("base-url") ? properties.baseUrl() : properties.timeout();
            assertThat(String.valueOf(bound), is(expected));
        });
    }

    private static void isolateFromEnvironment(MutablePropertySources propertySources)
    {
        propertySources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        propertySources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        try
        {
            propertySources.addLast(new ResourcePropertySource("classpath:application.properties"));
        } catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    @Configuration
    @EnableConfigurationProperties(AddressRegisterProperties.class)
    @Import(AddressRegisterConfig.class)
    static class AddressRegisterConfiguration
    {
    }
}
