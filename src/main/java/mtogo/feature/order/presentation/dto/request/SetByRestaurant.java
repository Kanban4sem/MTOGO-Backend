package mtogo.feature.order.presentation.dto.request;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import mtogo.feature.order.domain.OrderStatus;

// The status is one a restaurant manager sets. A rule on the field itself, so a
// broken rule names the status field that the client sent.
@Documented
@Constraint(validatedBy = SetByRestaurant.Validator.class)
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface SetByRestaurant {
    String message() default "must be a status a restaurant sets: ACCEPTED, REJECTED or READY";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SetByRestaurant, OrderStatus>
    {
        @Override
        public boolean isValid(OrderStatus status, ConstraintValidatorContext context)
        {
            // A missing status is reported by @NotNull alone.
            return status == null || status.isSetByRestaurant();
        }
    }
}
