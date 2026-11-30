package mtogo.exceptions;

import io.swagger.v3.oas.annotations.media.Schema;

public record BrokenRuleDTO(
        @Schema(nullable = true, description = "The field's path in the request body, with list indexes, or the name of the path, query or header parameter. Null when the rule covers the whole body or several parameters", example = "tiers[1].scale.serviceFee") String field,
        @Schema(description = "What the rule requires, safe to show to the user", example = "must be less than or equal to 1000.00") String message)
{
}
