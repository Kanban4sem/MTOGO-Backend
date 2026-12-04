package mtogo.feature.support.domain;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import mtogo.exceptions.NotFoundException;
import mtogo.feature.restaurant.domain.Restaurant;
import mtogo.feature.role.domain.RoleName;
import mtogo.feature.support.data.SupportConversationRepository;
import mtogo.feature.support.data.SupportMessageRepository;
import mtogo.feature.support.presentation.dto.request.OpenSupportConversationDTO;
import mtogo.feature.support.presentation.dto.request.SendSupportMessageDTO;
import mtogo.feature.support.presentation.dto.response.SupportConversationDTO;
import mtogo.feature.support.presentation.dto.response.SupportMessageDTO;
import mtogo.feature.user.data.UserRepository;
import mtogo.feature.user.domain.User;
import mtogo.feature.user.presentation.dto.response.UserDTO;
import mtogo.presentation.dto.response.PageDTO;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupportService
{
    private final SupportConversationRepository conversations;
    private final SupportMessageRepository messages;
    private final UserRepository users;
    private final SupportMapper mapper;
    private final Clock clock;

    public SupportService(SupportConversationRepository conversations, SupportMessageRepository messages,
            UserRepository users, SupportMapper mapper, Clock clock)
    {
        this.conversations = conversations;
        this.messages = messages;
        this.users = users;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional
    public SupportConversationDTO open(UserDTO actor, OpenSupportConversationDTO request)
    {
        Long restaurantId = users.findById(actor.id()).map(User::getRestaurant).map(Restaurant::getId).orElse(null);
        return open(actor.id(), restaurantId, actor.id(), SupportMessageSender.USER, request);
    }

    @Transactional
    public SupportConversationDTO contactManager(Long adminId, Long restaurantId, Long managerId,
            OpenSupportConversationDTO request)
    {
        if (!users.existsByIdAndRestaurant_IdAndRole_NameAndIsActiveTrue(managerId, restaurantId, RoleName.RESTAURANT))
        {
            throw new NotFoundException("Active restaurant manager not found for this restaurant");
        }
        return open(managerId, restaurantId, adminId, SupportMessageSender.ADMIN, request);
    }

    @Transactional(readOnly = true)
    public PageDTO<SupportConversationDTO> getConversations(UserDTO actor, int page, int size)
    {
        var pageable = PageRequest.of(page - 1, size);
        var result = isAdmin(actor)
                ? conversations.findAllByOrderByUpdatedAtDescIdDesc(pageable)
                : conversations.findAllByUserIdOrderByUpdatedAtDescIdDesc(actor.id(), pageable);
        return PageDTO.of(result, result.map(mapper::toDTO).getContent());
    }

    @Transactional(readOnly = true)
    public SupportConversationDTO getConversation(Long id, UserDTO actor)
    {
        return mapper.toDTO(findConversation(id, actor));
    }

    @Transactional(readOnly = true)
    public PageDTO<SupportMessageDTO> getMessages(Long id, UserDTO actor, int page, int size)
    {
        findConversation(id, actor);
        var result = messages.findAllByConversationIdOrderByIdAsc(id, PageRequest.of(page - 1, size));
        return PageDTO.of(result, result.map(mapper::toDTO).getContent());
    }

    @Transactional
    public SupportMessageDTO sendMessage(Long id, UserDTO actor, SendSupportMessageDTO request)
    {
        boolean isAdmin = isAdmin(actor);
        var result = isAdmin ? conversations.findLockedById(id) : conversations.findLockedByIdAndUserId(id, actor.id());
        SupportConversation conversation = result.orElseThrow(SupportService::missingConversation);
        SupportMessageSender sender = isAdmin ? SupportMessageSender.ADMIN : SupportMessageSender.USER;
        SupportMessage message = conversation.addMessage(actor.id(), sender, request.message().strip(), now());
        return mapper.toDTO(messages.save(message));
    }

    @Transactional
    public SupportConversationDTO close(Long id, Long adminId)
    {
        SupportConversation conversation = conversations.findLockedById(id)
                .orElseThrow(SupportService::missingConversation);
        conversation.close(adminId, now());
        return mapper.toDTO(conversation);
    }

    private SupportConversationDTO open(Long userId, Long restaurantId, Long authorId, SupportMessageSender sender,
            OpenSupportConversationDTO request)
    {
        Instant time = now();
        SupportConversation conversation = conversations
                .save(new SupportConversation(userId, restaurantId, request.subject().strip(), time));
        messages.save(conversation.addMessage(authorId, sender, request.message().strip(), time));
        return mapper.toDTO(conversation);
    }

    private SupportConversation findConversation(Long id, UserDTO actor)
    {
        var result = isAdmin(actor) ? conversations.findById(id) : conversations.findByIdAndUserId(id, actor.id());
        return result.orElseThrow(SupportService::missingConversation);
    }

    private static boolean isAdmin(UserDTO actor)
    {
        return RoleName.ADMIN.name().equals(actor.role());
    }

    private Instant now()
    {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static NotFoundException missingConversation()
    {
        return new NotFoundException("Support conversation not found");
    }
}
