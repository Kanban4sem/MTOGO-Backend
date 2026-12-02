package mtogo.testsupport;

import java.util.List;
import java.util.Map;
import mtogo.exceptions.ApiException;
import mtogo.exceptions.BrokenRuleDTO;

public final class BrokenRuleUtil
{
    private BrokenRuleUtil()
    {
    }

    /**
     * The fields the exception's {@code errors} name, in their order, or an empty
     * list when it has none.
     */
    public static List<String> fields(ApiException exception)
    {
        Map<String, Object> properties = exception.getBody().getProperties();
        if (properties == null || !(properties.get("errors") instanceof List<?> errors))
        {
            return List.of();
        }
        return errors.stream().map(error -> ((BrokenRuleDTO) error).field()).toList();
    }
}
