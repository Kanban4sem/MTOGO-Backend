package mtogo.feature.user.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import mtogo.feature.user.domain.DeliveryAgentApplicationService;
import mtogo.feature.user.presentation.dto.request.SubmitDeliveryAgentApplicationDTO;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/delivery-agent-applications")
@Tag(name = "Delivery agent applications")
public class DeliveryAgentApplicationController
{
    private final DeliveryAgentApplicationService applications;

    public DeliveryAgentApplicationController(DeliveryAgentApplicationService applications)
    {
        this.applications = applications;
    }

    @PostMapping
    @PreAuthorize("permitAll()")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Apply to become a delivery agent")
    @ApiResponse(responseCode = "201", description = "Application submitted", content = @Content)
    @ApiResponse(responseCode = "400", description = "The application details or password break the rules")
    @ApiResponse(responseCode = "409", description = "The email belongs to an account or a pending application")
    public void submit(@Valid @RequestBody SubmitDeliveryAgentApplicationDTO request)
    {
        applications.submit(request);
    }
}
