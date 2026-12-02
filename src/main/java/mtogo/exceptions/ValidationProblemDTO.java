package mtogo.exceptions;

import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

// Describes the 400 problem detail in the OpenAPI specification only.
// GlobalExceptionHandler builds the response as a ProblemDetail.
@Schema(description = "A problem detail. When the request body or a parameter breaks a validation rule, errors lists each broken rule")
public record ValidationProblemDTO(@Schema(example = "Bad Request") String title, @Schema(example = "400") int status,
        @Schema(example = "Invalid request content.") String detail,
        @Schema(example = "/v1/admin/commission-scales/tiers") String instance,
        @Schema(description = "One entry per broken rule, sorted by field. A 400 from a business rule has it only when the rule belongs to fields, such as an address the address register doesn't know") List<BrokenRuleDTO> errors)
{
}
