package mtogo.feature.restaurant.presentation.dto.request;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.net.URI;
import java.net.URISyntaxException;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ImageReference.Validator.class)
public @interface ImageReference {
    String message() default "must be an HTTP(S) URL or a path from the frontend origin";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ImageReference, String>
    {
        @Override
        public boolean isValid(String value, ConstraintValidatorContext context)
        {
            if (value == null || value.isBlank())
            {
                return true;
            }
            try
            {
                URI uri = new URI(value);
                if (value.startsWith("/"))
                {
                    return !value.startsWith("//");
                }
                String scheme = uri.getScheme();
                return ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) && uri.getHost() != null
                        && uri.getRawUserInfo() == null;
            } catch (URISyntaxException exception)
            {
                return false;
            }
        }
    }
}
