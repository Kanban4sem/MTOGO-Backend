package mtogo.feature.support.presentation;

import java.net.URI;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import mtogo.feature.support.domain.SupportService;
import mtogo.feature.support.presentation.dto.request.OpenSupportConversationDTO;
import mtogo.feature.support.presentation.dto.request.SendSupportMessageDTO;
import mtogo.feature.support.presentation.dto.response.SupportConversationDTO;
import mtogo.feature.support.presentation.dto.response.SupportMessageDTO;
import mtogo.presentation.dto.response.PageDTO;
import mtogo.security.AuthenticatedAccount;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Support", description = "Private conversations between an account and MTOGO admins")
public class SupportController
{
    private static final String CONVERSATIONS = "/v1/support-conversations";
    private static final String CONVERSATION = CONVERSATIONS + "/{id}";
    private static final String MESSAGES = CONVERSATION + "/messages";

    private final SupportService support;

    public SupportController(SupportService support)
    {
        this.support = support;
    }

    @PostMapping(CONVERSATIONS)
    @PreAuthorize("hasAnyRole('CUSTOMER', 'RESTAURANT', 'DELIVERY_AGENT')")
    @Operation(summary = "Open a support conversation with an initial message")
    @ApiResponse(responseCode = "201", description = "The conversation was created")
    @ApiResponse(responseCode = "400", description = "The subject or initial message is invalid")
    public ResponseEntity<SupportConversationDTO> open(@Valid @RequestBody OpenSupportConversationDTO request,
            @AuthenticationPrincipal AuthenticatedAccount account)
    {
        return created(support.open(account.user(), request));
    }

    @PostMapping("/v1/admin/restaurants/{restaurantId}/managers/{managerId}/support-conversations")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Open a conversation with a restaurant manager")
    @ApiResponse(responseCode = "201", description = "The conversation was created")
    @ApiResponse(responseCode = "400", description = "The IDs, subject or initial message are invalid")
    @ApiResponse(responseCode = "404", description = "The target is not an active manager of this restaurant")
    public ResponseEntity<SupportConversationDTO> contactManager(@PathVariable @Positive Long restaurantId,
            @PathVariable @Positive Long managerId, @Valid @RequestBody OpenSupportConversationDTO request,
            @AuthenticationPrincipal AuthenticatedAccount admin)
    {
        return created(support.contactManager(admin.user().id(), restaurantId, managerId, request));
    }

    @GetMapping(CONVERSATIONS)
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "List one's support conversations, or all conversations for admins, newest activity first")
    @ApiResponse(responseCode = "400", description = "The paging parameters are invalid")
    public PageDTO<SupportConversationDTO> getConversations(@AuthenticationPrincipal AuthenticatedAccount account,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size)
    {
        return support.getConversations(account.user(), page, size);
    }

    @GetMapping(CONVERSATION)
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Read a support conversation and its status")
    @ApiResponse(responseCode = "400", description = "The conversation ID is invalid")
    @ApiResponse(responseCode = "404", description = "The conversation is missing or inaccessible")
    public SupportConversationDTO getConversation(@PathVariable @Positive Long id,
            @AuthenticationPrincipal AuthenticatedAccount account)
    {
        return support.getConversation(id, account.user());
    }

    @GetMapping(MESSAGES)
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "List messages in a support conversation, first message first")
    @ApiResponse(responseCode = "400", description = "The conversation ID or paging parameters are invalid")
    @ApiResponse(responseCode = "404", description = "The conversation is missing or inaccessible")
    public PageDTO<SupportMessageDTO> getMessages(@PathVariable @Positive Long id,
            @AuthenticationPrincipal AuthenticatedAccount account, @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size)
    {
        return support.getMessages(id, account.user(), page, size);
    }

    @PostMapping(MESSAGES)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Send a message in an open support conversation")
    @ApiResponse(responseCode = "201", description = "The message was sent")
    @ApiResponse(responseCode = "400", description = "The conversation ID or message is invalid")
    @ApiResponse(responseCode = "404", description = "The conversation is missing or inaccessible")
    @ApiResponse(responseCode = "409", description = "The conversation is closed")
    public SupportMessageDTO sendMessage(@PathVariable @Positive Long id,
            @Valid @RequestBody SendSupportMessageDTO request, @AuthenticationPrincipal AuthenticatedAccount account)
    {
        return support.sendMessage(id, account.user(), request);
    }

    @PutMapping("/v1/admin/support-conversations/{id}/closure")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Close a support conversation and preserve its message history")
    @ApiResponse(responseCode = "400", description = "The conversation ID is invalid")
    @ApiResponse(responseCode = "404", description = "The conversation does not exist")
    public SupportConversationDTO close(@PathVariable @Positive Long id,
            @AuthenticationPrincipal AuthenticatedAccount admin)
    {
        return support.close(id, admin.user().id());
    }

    private static ResponseEntity<SupportConversationDTO> created(SupportConversationDTO conversation)
    {
        return ResponseEntity.created(URI.create(CONVERSATIONS + "/" + conversation.id())).body(conversation);
    }
}
