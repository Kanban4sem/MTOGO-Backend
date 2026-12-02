package mtogo.feature.user.presentation;

import java.net.URI;
import java.security.Principal;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import mtogo.feature.user.presentation.dto.response.AuthenticatedUserDTO;
import mtogo.feature.user.domain.UserService;
import mtogo.feature.user.presentation.dto.request.LoginUserDTO;
import mtogo.feature.user.presentation.dto.request.SelectLoginRoleDTO;
import mtogo.feature.user.presentation.dto.request.RegisterUserDTO;
import mtogo.feature.user.presentation.dto.request.UpdateCustomerProfileDTO;
import mtogo.feature.user.presentation.dto.response.UserDTO;
import mtogo.feature.user.presentation.dto.response.LoginResultDTO;
import mtogo.feature.user.presentation.dto.response.RoleSelectionDTO;
import mtogo.security.AuthenticatedAccount;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/users")
@Tag(name = "Users", description = "Account registration, authentication and the current user")
public class UserController
{
    private final UserService users;

    public UserController(UserService users)
    {
        this.users = users;
    }

    @PostMapping
    @PreAuthorize("permitAll()")
    @Operation(summary = "Register a customer account")
    @ApiResponse(responseCode = "201", description = "Customer created", content = @Content(schema = @Schema(implementation = UserDTO.class)))
    @ApiResponse(responseCode = "400", description = "Invalid registration fields or incomplete address")
    @ApiResponse(responseCode = "409", description = "Email already exists")
    @ApiResponse(responseCode = "503", description = "Registration is temporarily paused", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<UserDTO> register(@Valid @RequestBody RegisterUserDTO request)
    {
        UserDTO user = users.register(request);
        return ResponseEntity.created(URI.create("/v1/users/me")).body(user);
    }

    @PostMapping("/login")
    @PreAuthorize("permitAll()")
    @Operation(summary = "Log in or receive a challenge to choose a role")
    @ApiResponse(responseCode = "200", description = "Session for an account with one role, role selection for multiple roles", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(oneOf = {
            AuthenticatedUserDTO.class, RoleSelectionDTO.class})))
    @ApiResponse(responseCode = "400", description = "Invalid login fields")
    @ApiResponse(responseCode = "401", description = "Invalid email or password")
    @ApiResponse(responseCode = "503", description = "Login is temporarily paused", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    public LoginResultDTO login(@Valid @RequestBody LoginUserDTO request)
    {
        return users.login(request);
    }

    @PostMapping("/login/role")
    @PreAuthorize("permitAll()")
    @Operation(summary = "Choose an available role to receive a Bearer access token")
    @ApiResponse(responseCode = "401", description = "The role-selection token is invalid or expired")
    @ApiResponse(responseCode = "403", description = "The selected role is unavailable")
    @ApiResponse(responseCode = "503", description = "Login is temporarily paused", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    public AuthenticatedUserDTO selectRole(@Valid @RequestBody SelectLoginRoleDTO request)
    {
        return users.selectRole(request);
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Get the current user and profile")
    public UserDTO getCurrent(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedAccount account)
    {
        return account.user();
    }

    @PutMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Update the current customer's name and phone number")
    @ApiResponse(responseCode = "400", description = "Invalid name or phone number")
    public UserDTO updateCustomerProfile(@Valid @RequestBody UpdateCustomerProfileDTO request, Principal principal)
    {
        return users.updateCustomerProfile(Long.valueOf(principal.getName()), request);
    }

    @PostMapping("/logout")
    @PreAuthorize("isAuthenticated()")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Log out on every device by revoking all existing access tokens")
    public ResponseEntity<Void> logout(Principal principal)
    {
        users.logout(Long.valueOf(principal.getName()));
        return ResponseEntity.noContent().build();
    }
}
