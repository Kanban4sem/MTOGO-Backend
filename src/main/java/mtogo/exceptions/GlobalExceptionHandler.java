package mtogo.exceptions;

import java.lang.annotation.Annotation;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ElementKind;
import jakarta.validation.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.introspect.BeanPropertyDefinition;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler
{
    // Shared with SecurityConfig, so a 403 looks the same whether the filter
    // chain or method security denies the request.
    public static final String ACCESS_DENIED = "Access is denied";

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final Comparator<BrokenRuleDTO> BY_FIELD = Comparator
            .comparing(BrokenRuleDTO::field, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(BrokenRuleDTO::message);

    private final ObjectMapper mapper;

    public GlobalExceptionHandler(ObjectMapper mapper)
    {
        this.mapper = mapper;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Object> handleApiException(ApiException exception, WebRequest request)
    {
        LOG.warn("Request failed with {}: {}", exception.getStatusCode().value(), exception.getBody().getDetail());
        return handleErrorResponseException(exception, exception.getHeaders(), exception.getStatusCode(), request);
    }

    // Spring's problem detail keeps its status, title and detail. errors names
    // each broken rule, so the client can show the message at the field.
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request)
    {
        MethodParameter parameter = exception.getParameter();
        addErrors(exception, exception.getBindingResult().getAllErrors().stream().map(error -> {
            String field = error.contains(ConstraintViolation.class)
                    ? field(parameter, error.unwrap(ConstraintViolation.class))
                    : error instanceof FieldError fieldError ? fieldError.getField() : null;
            return new BrokenRuleDTO(field, error.getDefaultMessage());
        }));
        return super.handleMethodArgumentNotValid(exception, headers, status, request);
    }

    // Spring validates the whole method instead of each argument when a path,
    // query or header parameter has a rule, so a @Valid request body on the same
    // method also ends up here. A rule across several parameters has no field.
    // Spring raises this only when a rule on a single parameter breaks, so a
    // broken rule across parameters alone doesn't reach the handler.
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request)
    {
        Stream<BrokenRuleDTO> parameterRules = exception.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new BrokenRuleDTO(field(result, error), error.getDefaultMessage())));
        Stream<BrokenRuleDTO> crossParameterRules = exception.getCrossParameterValidationResults().stream()
                .map(error -> new BrokenRuleDTO(null, error.getDefaultMessage()));
        addErrors(exception, Stream.concat(parameterRules, crossParameterRules));
        return super.handleHandlerMethodValidationException(exception, headers, status, request);
    }

    // Method security throws inside the controller call, so this handler sees
    // the denial before Spring Security's own 403 handler could.
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException exception)
    {
        LOG.warn("Request failed with 403: {}", exception.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ACCESS_DENIED);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleConflict(DataIntegrityViolationException exception)
    {
        LOG.warn("A database constraint rejected the operation");
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "The request conflicts with existing data");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception exception)
    {
        String errorId = UUID.randomUUID().toString();
        LOG.error("Unexpected failure {}", errorId, exception);
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal server error");
        detail.setProperty("errorId", errorId);
        return detail;
    }

    private static void addErrors(ErrorResponse exception, Stream<BrokenRuleDTO> rules)
    {
        List<BrokenRuleDTO> errors = rules.sorted(BY_FIELD).toList();
        LOG.warn("Request failed with 400: {}", errors);
        exception.getBody().setProperty("errors", errors);
    }

    private String field(ParameterValidationResult result, MessageSourceResolvable error)
    {
        return field(result.getMethodParameter(), result.unwrap(error, ConstraintViolation.class));
    }

    // Names the broken rule as the client sends it: a parameter by its request
    // name, and a step in the body by the JSON name Jackson reads it from, so
    // @JsonProperty and naming strategies apply. A rule on the whole body, or
    // on a property Jackson doesn't read, has no field.
    private String field(MethodParameter parameter, ConstraintViolation<?> violation)
    {
        StringBuilder path = new StringBuilder(requestName(parameter));
        JavaType type = mapper.constructType(parameter.getGenericParameterType());
        for (Path.Node node : violation.getPropertyPath())
        {
            if (node.isInIterable())
            {
                path.append('[').append(Objects.requireNonNullElse(node.getIndex(), node.getKey())).append(']');
                type = type.getContentType();
            }
            if (node.getKind() == ElementKind.PROPERTY)
            {
                BeanPropertyDefinition property = jsonProperty(type, node.getName());
                if (property == null)
                {
                    return null;
                }
                path.append(path.isEmpty() ? "" : ".").append(property.getName());
                type = property.getPrimaryType();
            }
        }
        return path.isEmpty() ? null : path.toString();
    }

    private BeanPropertyDefinition jsonProperty(JavaType type, String javaName)
    {
        return mapper._deserializationContext().introspectBeanDescriptionForCreation(type).findProperties().stream()
                .filter(property -> property.couldDeserialize() && property.getInternalName().equals(javaName))
                .findFirst().orElse(null);
    }

    // The body has no name of its own: its fields are named from its root.
    private static String requestName(MethodParameter parameter)
    {
        return Stream
                .of(requestName(parameter, RequestParam.class, RequestParam::value, RequestParam::name),
                        requestName(parameter, PathVariable.class, PathVariable::value, PathVariable::name),
                        requestName(parameter, RequestHeader.class, RequestHeader::value, RequestHeader::name))
                .filter(Objects::nonNull).findFirst().orElse("");
    }

    private static <A extends Annotation> String requestName(MethodParameter parameter, Class<A> type,
            Function<A, String> value, Function<A, String> name)
    {
        A annotation = parameter.getParameterAnnotation(type);
        if (annotation == null)
        {
            return null;
        }
        return Stream.of(value.apply(annotation), name.apply(annotation)).filter(text -> !text.isEmpty()).findFirst()
                .orElse(parameter.getParameterName());
    }
}
