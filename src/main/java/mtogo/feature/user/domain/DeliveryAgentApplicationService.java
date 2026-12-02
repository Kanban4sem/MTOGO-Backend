package mtogo.feature.user.domain;

import java.util.List;
import mtogo.exceptions.BadRequestException;
import mtogo.exceptions.ConflictException;
import mtogo.exceptions.NotFoundException;
import mtogo.feature.role.data.RoleRepository;
import mtogo.feature.role.domain.RoleName;
import mtogo.feature.user.data.DeliveryAgentApplicationRepository;
import mtogo.feature.user.data.UserRepository;
import mtogo.feature.user.presentation.dto.request.DecideDeliveryAgentApplicationDTO;
import mtogo.feature.user.presentation.dto.request.SubmitDeliveryAgentApplicationDTO;
import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationDTO;
import mtogo.security.PasswordService;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryAgentApplicationService
{
    private final DeliveryAgentApplicationRepository applications;
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordService passwords;
    private final DeliveryAgentApplicationMapper mapper;

    DeliveryAgentApplicationService(DeliveryAgentApplicationRepository applications, UserRepository users,
            RoleRepository roles, PasswordService passwords, DeliveryAgentApplicationMapper mapper)
    {
        this.applications = applications;
        this.users = users;
        this.roles = roles;
        this.passwords = passwords;
        this.mapper = mapper;
    }

    @Transactional
    public void submit(SubmitDeliveryAgentApplicationDTO request)
    {
        if (!request.password().equals(request.confirmPassword()))
        {
            throw new BadRequestException("Passwords must match");
        }
        String email = EmailUtil.normalize(request.email());
        if (applications.existsByEmailAndStatus(email, DeliveryAgentApplicationStatus.PENDING))
        {
            throw new ConflictException("An application with this email is already pending");
        }
        requireUnusedEmail(email);
        applications.saveAndFlush(new DeliveryAgentApplication(email, request.firstName().strip(),
                request.lastName().strip(), request.phoneNumber().strip(), passwords.hash(request.password())));
    }

    @Transactional(readOnly = true)
    public List<DeliveryAgentApplicationDTO> getAll()
    {
        return applications.findAll(Sort.by(Sort.Direction.DESC, "id")).stream().map(mapper::toDTO).toList();
    }

    @Transactional
    public DeliveryAgentApplicationDTO decide(Long id, DecideDeliveryAgentApplicationDTO request)
    {
        DeliveryAgentApplication application = applications.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Delivery agent application not found"));
        if (application.getStatus() != DeliveryAgentApplicationStatus.PENDING)
        {
            throw new ConflictException("Delivery agent application has already been decided");
        }
        if (request.decision() == DecideDeliveryAgentApplicationDTO.Decision.APPROVED)
        {
            requireUnusedEmail(application.getEmail());
            User user = mapper.toUser(application);
            user.activate(application.getPasswordHash(), roles.findByName(RoleName.DELIVERY_AGENT).orElseThrow(), null);
            users.saveAndFlush(user);
            application.decide(DeliveryAgentApplicationStatus.APPROVED);
        } else
        {
            application.decide(DeliveryAgentApplicationStatus.REJECTED);
        }
        return mapper.toDTO(application);
    }

    private void requireUnusedEmail(String email)
    {
        if (users.existsByEmail(email))
        {
            throw new ConflictException("An account with this email already exists");
        }
    }
}
