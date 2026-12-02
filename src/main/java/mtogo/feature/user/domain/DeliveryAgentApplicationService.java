package mtogo.feature.user.domain;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import mtogo.exceptions.ConflictException;
import mtogo.exceptions.NotFoundException;
import mtogo.feature.role.data.RoleRepository;
import mtogo.feature.role.domain.RoleName;
import mtogo.feature.user.data.DeliveryAgentApplicationRepository;
import mtogo.feature.user.data.UserRepository;
import mtogo.feature.user.presentation.dto.request.RejectDeliveryAgentApplicationDTO;
import mtogo.feature.user.presentation.dto.request.SubmitCustomerDeliveryAgentApplicationDTO;
import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationDTO;
import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationNotificationDTO;
import mtogo.feature.user.presentation.dto.response.DeliveryAgentApplicationNotificationDetailDTO;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryAgentApplicationService
{
    private final DeliveryAgentApplicationRepository applications;
    private final UserRepository users;
    private final RoleRepository roles;
    private final DeliveryAgentApplicationMapper mapper;
    private final Clock clock;

    DeliveryAgentApplicationService(DeliveryAgentApplicationRepository applications, UserRepository users,
            RoleRepository roles, DeliveryAgentApplicationMapper mapper, Clock clock)
    {
        this.applications = applications;
        this.users = users;
        this.roles = roles;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional
    public DeliveryAgentApplicationDTO submit(Long customerId, SubmitCustomerDeliveryAgentApplicationDTO request)
    {
        // Serialize submissions with each other and with grants of the delivery agent
        // role.
        User customer = users.findByIdForUpdate(customerId).filter(User::isActive)
                .orElseThrow(() -> new AccessDeniedException("An active customer account is required"));
        if (customer.getRole().getName() != RoleName.CUSTOMER)
        {
            throw new AccessDeniedException("A customer account is required");
        }
        if (customer.availableRoles().contains(RoleName.DELIVERY_AGENT))
        {
            throw new ConflictException("The account already has the delivery agent role");
        }
        if (applications.existsByCustomerIdAndStatus(customerId, DeliveryAgentApplicationStatus.PENDING))
        {
            throw new ConflictException("The account already has a pending application");
        }
        return mapper.toDTO(applications
                .saveAndFlush(new DeliveryAgentApplication(customer, request.title(), request.description())));
    }

    @Transactional(readOnly = true)
    public Optional<DeliveryAgentApplicationDTO> getLatest(Long customerId)
    {
        return applications.findFirstByCustomerIdOrderByIdDesc(customerId).map(mapper::toDTO);
    }

    @Transactional(readOnly = true)
    public List<DeliveryAgentApplicationDTO> getAll()
    {
        return applications.findAll(Sort.by(Sort.Direction.DESC, "id")).stream().map(mapper::toDTO).toList();
    }

    @Transactional
    public DeliveryAgentApplicationDTO approve(Long id)
    {
        DeliveryAgentApplication application = requirePending(id);
        if (application.getCustomerId() == null)
        {
            createLegacyAccount(application);
        } else
        {
            User customer = users.findByIdForUpdate(application.getCustomerId()).orElseThrow();
            customer.grantDeliveryAgentRole();
        }
        application.approve();
        return mapper.toDTO(application);
    }

    @Transactional
    public DeliveryAgentApplicationDTO reject(Long id, RejectDeliveryAgentApplicationDTO request)
    {
        DeliveryAgentApplication application = requirePending(id);
        application.reject(request.rejectionReason(), clock.instant());
        return mapper.toDTO(application);
    }

    @Transactional(readOnly = true)
    public List<DeliveryAgentApplicationNotificationDTO> getNotifications(Long customerId)
    {
        return applications.findAllByCustomerIdAndRejectedAtIsNotNullOrderByRejectedAtDescIdDesc(customerId).stream()
                .map(mapper::toNotification).toList();
    }

    @Transactional(readOnly = true)
    public DeliveryAgentApplicationNotificationDetailDTO getNotification(Long customerId, Long id)
    {
        return mapper.toNotificationDetail(requireNotification(customerId, id));
    }

    @Transactional
    public void markNotificationRead(Long customerId, Long id)
    {
        requireNotification(customerId, id).markNotificationRead();
    }

    private DeliveryAgentApplication requireNotification(Long customerId, Long id)
    {
        return applications.findByIdAndCustomerIdAndRejectedAtIsNotNull(id, customerId)
                .orElseThrow(() -> new NotFoundException("Delivery agent application notification not found"));
    }

    private DeliveryAgentApplication requirePending(Long id)
    {
        DeliveryAgentApplication application = applications.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Delivery agent application not found"));
        if (application.getStatus() != DeliveryAgentApplicationStatus.PENDING)
        {
            throw new ConflictException("Delivery agent application has already been decided");
        }
        return application;
    }

    private void createLegacyAccount(DeliveryAgentApplication application)
    {
        if (users.existsByEmail(application.getEmail()))
        {
            throw new ConflictException("An account with this email already exists");
        }
        User user = mapper.toUser(application);
        user.activate(application.getPasswordHash(), roles.findByName(RoleName.DELIVERY_AGENT).orElseThrow(), null);
        users.saveAndFlush(user);
    }
}
