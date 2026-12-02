package mtogo.feature.user.domain;

import mtogo.feature.role.domain.RoleName;
import mtogo.feature.role.data.RoleRepository;
import mtogo.exceptions.*;
import mtogo.feature.user.data.*;
import mtogo.feature.user.presentation.dto.request.LoginUserDTO;
import mtogo.feature.user.presentation.dto.request.SelectLoginRoleDTO;
import mtogo.feature.user.presentation.dto.request.RegisterUserDTO;
import mtogo.feature.user.presentation.dto.request.UpdateCustomerProfileDTO;
import mtogo.feature.user.presentation.dto.response.UserDTO;
import mtogo.feature.user.presentation.dto.response.AuthenticatedUserDTO;
import mtogo.feature.user.presentation.dto.response.LoginResultDTO;
import mtogo.feature.user.presentation.dto.response.RoleSelectionDTO;
import mtogo.security.JwtService;
import mtogo.security.PasswordService;
import mtogo.feature.address.domain.AddressService;
import mtogo.feature.address.domain.AddressValidator;
import mtogo.feature.address.domain.CheckedAddress;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService
{
    private final UserRepository users;
    private final RoleRepository roles;
    private final UserMapper mapper;
    private final PasswordService passwords;
    private final AddressValidator addressValidator;
    private final AddressService addressService;
    private final JwtService tokens;

    public UserService(UserRepository users, RoleRepository roles, UserMapper mapper, PasswordService passwords,
            AddressValidator addressValidator, AddressService addressService, JwtService tokens)
    {
        this.users = users;
        this.roles = roles;
        this.mapper = mapper;
        this.passwords = passwords;
        this.addressValidator = addressValidator;
        this.addressService = addressService;
        this.tokens = tokens;
    }

    @Transactional
    public UserDTO register(RegisterUserDTO request)
    {
        if (!request.password().equals(request.confirmPassword()))
        {
            throw new BadRequestException("Passwords must match");
        }
        addressValidator.validate(request.postalCode(), request.city(), request.country());
        String email = EmailUtil.normalize(request.email());
        if (users.existsByEmail(email))
        {
            throw new ConflictException("An account with this email already exists");
        }
        // After the email check, so a duplicate registration spends none of the
        // address register's quota.
        CheckedAddress postalArea = addressService.checkPostalArea(RegisterUserDTO.POSTAL_AREA_PATHS,
                request.postalCode(), request.city());
        User user = mapper.toEntity(request, postalArea);
        user.activate(passwords.hash(request.password()), roles.findByName(RoleName.CUSTOMER).orElseThrow(), null);
        return mapper.toDTO(users.saveAndFlush(user));
    }

    @Transactional(readOnly = true)
    public LoginResultDTO login(LoginUserDTO request)
    {
        User user = users.findByEmail(EmailUtil.normalize(request.email())).orElse(null);
        boolean matches = passwords.matches(request.password(), user == null ? null : user.getPasswordHash());
        if (user == null || !matches || !user.isActive())
        {
            throw new UnauthorizedException("Invalid email or password");
        }
        var availableRoles = user.availableRoles();
        if (availableRoles.size() > 1)
        {
            return new RoleSelectionDTO(tokens.issueRoleSelection(user.getId(), user.getSessionVersion()),
                    availableRoles);
        }
        return issueSession(user, availableRoles.getFirst());
    }

    @Transactional(readOnly = true)
    public AuthenticatedUserDTO selectRole(SelectLoginRoleDTO request)
    {
        JwtService.VerifiedToken challenge = tokens.verifyRoleSelection(request.roleSelectionToken());
        User user = requireCurrentSession(challenge);
        if (!user.availableRoles().contains(request.role()))
        {
            throw new AccessDeniedException("The selected role is unavailable");
        }
        return issueSession(user, request.role());
    }

    @Transactional(readOnly = true)
    public UserDTO authenticate(String token)
    {
        JwtService.VerifiedToken verified = tokens.verify(token);
        User user = requireCurrentSession(verified);
        if (!user.availableRoles().contains(verified.role()))
        {
            throw new UnauthorizedException("Invalid access token");
        }
        return mapper.toDTO(user, verified.role());
    }

    @Transactional
    public UserDTO updateCustomerProfile(Long userId, UpdateCustomerProfileDTO request)
    {
        User user = requireActiveUser(users.findByIdForUpdate(userId).orElse(null));
        mapper.updateProfile(user.getProfile(), request);
        return mapper.toDTO(user);
    }

    @Transactional
    public void logout(Long userId)
    {
        users.revokeSessions(userId);
    }

    private AuthenticatedUserDTO issueSession(User user, RoleName role)
    {
        var token = tokens.issue(user.getId(), user.getSessionVersion(), role);
        return new AuthenticatedUserDTO(token.value(), "Bearer", token.expiresAt(), mapper.toDTO(user, role));
    }

    private User requireCurrentSession(JwtService.VerifiedToken token)
    {
        User user = requireActiveUser(token.userId());
        if (user.getSessionVersion() != token.sessionVersion())
        {
            throw new UnauthorizedException("Session has expired");
        }
        return user;
    }

    private User requireActiveUser(Long userId)
    {
        return requireActiveUser(users.findById(userId).orElse(null));
    }

    private static User requireActiveUser(User user)
    {
        if (user == null || !user.isActive())
        {
            throw new UnauthorizedException("Invalid access token");
        }
        return user;
    }

}
