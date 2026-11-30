package mtogo.exceptions;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.Valid;
import jakarta.validation.constraintvalidation.SupportedValidationTarget;
import jakarta.validation.constraintvalidation.ValidationTarget;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

// Endpoints that exist only in GlobalExceptionHandlerTest, one per way a request
// can break a validation rule, so the test doesn't depend on any feature's rules.
// A @TestConfiguration, so component scanning in other tests leaves it out.
@TestConfiguration
class ValidationTestEndpoints
{
    static final String PATH = "/test/validation";

    // The endpoints need no token, so the test needs no user.
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    SecurityFilterChain validationTestChain(HttpSecurity http)
    {
        return http.securityMatcher(PATH + "/**").authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .csrf(AbstractHttpConfigurer::disable).build();
    }

    record Basket(@NotBlank String owner, @JsonProperty("paused") @NotNull Boolean isPaused,
            @NotNull List<@NotNull @Valid Line> lines, @Valid Contact contact)
    {
        @JsonIgnore
        @AssertTrue(message = "must not hold more than 10 items in all")
        public boolean isWithinLimit()
        {
            return lines == null || lines.stream().filter(line -> line != null && line.quantity() != null)
                    .mapToInt(Line::quantity).sum() <= 10;
        }
    }

    record Line(@NotNull @Min(1) Integer quantity,
            @JsonProperty("unit_price") @NotNull @DecimalMin("0.01") BigDecimal unitPrice)
    {
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record Contact(@NotBlank String phoneNumber)
    {
    }

    record Filter(@Min(1) Integer minimum)
    {
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy = OrderedRange.Validator.class)
    @interface OrderedRange {
        String message() default "from must not be after to";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};

        @SupportedValidationTarget(ValidationTarget.PARAMETERS)
        class Validator implements ConstraintValidator<OrderedRange, Object[]>
        {
            @Override
            public boolean isValid(Object[] parameters, ConstraintValidatorContext context)
            {
                return (int) parameters[0] <= (int) parameters[1];
            }
        }
    }

    @RestController
    @RequestMapping(PATH)
    static class Controller
    {
        @PutMapping("/basket")
        @ApiResponse(responseCode = "400", description = "The basket breaks the rules")
        void basket(@Valid @RequestBody Basket basket)
        {
        }

        @GetMapping("/items/{id}")
        void item(@PathVariable("id") @Positive long itemId)
        {
        }

        @GetMapping("/search")
        void search(@RequestParam("per_page") @Min(1) int perPage,
                @RequestHeader(name = "X-Limit", required = false) @Max(5) Integer limit)
        {
        }

        @GetMapping("/ids")
        void ids(@RequestParam List<@Min(1) Integer> ids)
        {
        }

        @GetMapping("/filter")
        void filter(@Valid @ModelAttribute Filter filter)
        {
        }

        @GetMapping("/range")
        @OrderedRange
        void range(@RequestParam @Min(0) int from, @RequestParam int to)
        {
        }

        @PutMapping("/combined")
        void combined(@RequestParam @Min(1) int count, @Valid @RequestBody Basket basket)
        {
        }

        @PutMapping("/business")
        void business()
        {
            throw new BadRequestException("The basket is closed");
        }

        @GetMapping("/unvalidated")
        void unvalidated(@RequestParam int count)
        {
        }
    }
}
