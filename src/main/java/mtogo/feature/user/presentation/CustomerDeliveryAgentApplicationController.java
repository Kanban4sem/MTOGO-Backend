package mtogo.feature.user.presentation;

import java.security.Principal;
import java.util.List;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import mtogo.feature.user.domain.DeliveryAgentApplicationService;
import mtogo.feature.user.presentation.dto.request.SubmitCustomerDeliveryAgentApplicationDTO;
import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationDTO;
import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationNotificationDTO;
import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationNotificationDetailDTO;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/customer/delivery-agent-applications")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Customer delivery agent applications")
public class CustomerDeliveryAgentApplicationController
{
    private final DeliveryAgentApplicationService applications;

    public CustomerDeliveryAgentApplicationController(DeliveryAgentApplicationService applications)
    {
        this.applications = applications;
    }

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Apply for the delivery agent role on the current account")
    @ApiResponse(responseCode = "409", description = "An application is pending or the account already has the role")
    public DeliveryAgentApplicationDTO submit(@Valid @RequestBody SubmitCustomerDeliveryAgentApplicationDTO request,
            Principal principal)
    {
        return applications.submit(Long.valueOf(principal.getName()), request);
    }

    @GetMapping("/latest")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Get the current customer's latest delivery agent application")
    @ApiResponse(responseCode = "200", description = "The customer's latest application", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = DeliveryAgentApplicationDTO.class)))
    @ApiResponse(responseCode = "204", description = "The customer has not applied", content = @Content)
    public ResponseEntity<DeliveryAgentApplicationDTO> getLatest(Principal principal)
    {
        return applications.getLatest(Long.valueOf(principal.getName())).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/notifications")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "List the current customer's rejection notifications, newest first")
    public List<DeliveryAgentApplicationNotificationDTO> getNotifications(Principal principal)
    {
        return applications.getNotifications(Long.valueOf(principal.getName()));
    }

    @GetMapping("/notifications/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Get the rejection reason and read state of a notification")
    @ApiResponse(responseCode = "404", description = "The notification does not exist for the current customer")
    public DeliveryAgentApplicationNotificationDetailDTO getNotification(@PathVariable @Positive Long id,
            Principal principal)
    {
        return applications.getNotification(Long.valueOf(principal.getName()), id);
    }

    @PutMapping("/notifications/{id}/read")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Mark a rejection notification as read")
    @ApiResponse(responseCode = "204", description = "The notification is read", content = @Content)
    @ApiResponse(responseCode = "404", description = "The notification does not exist for the current customer")
    public void markNotificationRead(@PathVariable @Positive Long id, Principal principal)
    {
        applications.markNotificationRead(Long.valueOf(principal.getName()), id);
    }
}
