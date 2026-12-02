package mtogo.feature.user.presentation;

import java.util.List;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import mtogo.feature.user.domain.DeliveryAgentApplicationService;
import mtogo.feature.user.presentation.dto.request.DecideDeliveryAgentApplicationDTO;
import mtogo.feature.user.presentation.dto.request.RejectDeliveryAgentApplicationDTO;
import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationDTO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/admin/delivery-agent-applications")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin delivery agent applications")
public class AdminDeliveryAgentApplicationController
{
    private final DeliveryAgentApplicationService applications;

    public AdminDeliveryAgentApplicationController(DeliveryAgentApplicationService applications)
    {
        this.applications = applications;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List delivery agent applications in all statuses, newest first")
    public List<DeliveryAgentApplicationDTO> getAll()
    {
        return applications.getAll();
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Approve a pending delivery agent application")
    @ApiResponse(responseCode = "404", description = "The application does not exist")
    @ApiResponse(responseCode = "409", description = "The application is decided or approval conflicts with an account")
    public DeliveryAgentApplicationDTO decide(@PathVariable @Positive Long id,
            @Valid @RequestBody DecideDeliveryAgentApplicationDTO request)
    {
        return applications.approve(id);
    }

    @PutMapping("/{id}/rejection")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Reject a pending delivery agent application with a reason")
    @ApiResponse(responseCode = "404", description = "The application does not exist")
    @ApiResponse(responseCode = "409", description = "The application has already been decided")
    public DeliveryAgentApplicationDTO reject(@PathVariable @Positive Long id,
            @Valid @RequestBody RejectDeliveryAgentApplicationDTO request)
    {
        return applications.reject(id, request);
    }
}
