package mtogo.exceptions;

import java.util.List;
import org.springframework.http.HttpStatus;

public class BadRequestException extends ApiException
{
    public BadRequestException(String detail)
    {
        this(detail, (Throwable) null);
    }

    public BadRequestException(String detail, Throwable cause)
    {
        super(HttpStatus.BAD_REQUEST, detail, cause);
    }

    /**
     * A broken rule that belongs to fields of the request. The response names each
     * in {@code errors}, like a failed Bean Validation check, so the client can
     * show the message at the field.
     */
    public BadRequestException(String detail, List<BrokenRuleDTO> errors)
    {
        this(detail, (Throwable) null);
        getBody().setProperty("errors", errors.stream().sorted(BrokenRuleDTO.BY_FIELD).toList());
    }
}
