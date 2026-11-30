package mtogo.exceptions;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedArrayType;
import java.lang.reflect.AnnotatedParameterizedType;
import java.lang.reflect.AnnotatedType;
import java.util.Arrays;
import java.util.stream.Stream;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import jakarta.validation.Constraint;
import jakarta.validation.Valid;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;

// Documents the 400 that GlobalExceptionHandler returns for a request that breaks
// a validation rule, on every endpoint that validates its body or its parameters.
@Configuration
public class ValidationProblemConfig
{
    private static final String SCHEMA_REF = "#/components/schemas/" + ValidationProblemDTO.class.getSimpleName();
    private static final String DEFAULT_DESCRIPTION = "The request breaks a validation rule";

    @Bean
    public GlobalOpenApiCustomizer validationProblemSchemas()
    {
        return openApi -> ModelConverters.getInstance().readAll(ValidationProblemDTO.class)
                .forEach(openApi.getComponents()::addSchemas);
    }

    @Bean
    public GlobalOperationCustomizer validationProblemResponses()
    {
        return (operation, handlerMethod) -> {
            boolean validatesRequest = Arrays.stream(handlerMethod.getMethodParameters())
                    .anyMatch(ValidationProblemConfig::isValidated)
                    || Arrays.stream(handlerMethod.getMethod().getAnnotations())
                            .anyMatch(ValidationProblemConfig::isConstraint);
            if (validatesRequest)
            {
                if (operation.getResponses() == null)
                {
                    operation.setResponses(new ApiResponses());
                }
                ApiResponse badRequest = operation.getResponses().computeIfAbsent("400",
                        status -> new ApiResponse().description(DEFAULT_DESCRIPTION));
                badRequest.setContent(new Content().addMediaType("application/problem+json",
                        new MediaType().schema(new Schema<>().$ref(SCHEMA_REF))));
            }
            return operation;
        };
    }

    // A rule can sit on the parameter or inside its type, as in
    // List<@Min(1) Integer>.
    private static boolean isValidated(MethodParameter parameter)
    {
        return parameter.hasParameterAnnotation(Valid.class)
                || Arrays.stream(parameter.getParameterAnnotations()).anyMatch(ValidationProblemConfig::isConstraint)
                || hasConstraint(parameter.getParameter().getAnnotatedType());
    }

    private static boolean hasConstraint(AnnotatedType type)
    {
        Stream<AnnotatedType> elements = switch (type)
        {
            case AnnotatedParameterizedType parameterized ->
                Arrays.stream(parameterized.getAnnotatedActualTypeArguments());
            case AnnotatedArrayType array -> Stream.of(array.getAnnotatedGenericComponentType());
            default -> Stream.empty();
        };
        return Arrays.stream(type.getAnnotations()).anyMatch(ValidationProblemConfig::isConstraint)
                || elements.anyMatch(ValidationProblemConfig::hasConstraint);
    }

    private static boolean isConstraint(Annotation annotation)
    {
        return annotation.annotationType().isAnnotationPresent(Constraint.class);
    }
}
