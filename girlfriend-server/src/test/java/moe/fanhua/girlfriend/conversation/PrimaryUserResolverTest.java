package moe.fanhua.girlfriend.conversation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PrimaryUserResolverTest {

    private UserRepository userRepository;
    private ConversationRepository conversationRepository;
    private PrimaryUserResolver resolver;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        conversationRepository = mock(ConversationRepository.class);
        resolver = new PrimaryUserResolver(userRepository, conversationRepository, "2142954009");
    }

    private ConversationEntity conversation(Long userId) {
        ConversationEntity c = mock(ConversationEntity.class);
        when(c.getUserId()).thenReturn(userId);
        return c;
    }

    private UserEntity user(Long id, String externalId) {
        UserEntity u = mock(UserEntity.class);
        when(u.getId()).thenReturn(id);
        when(u.getExternalId()).thenReturn(externalId);
        return u;
    }

    @Test
    void picksUserOfMostRecentActiveConversation() {
        ConversationEntity c = conversation(2L);
        UserEntity u = user(2L, "1541523162");
        when(conversationRepository.findByStatusOrderByLastMessageAtDesc("ACTIVE")).thenReturn(List.of(c));
        when(userRepository.findById(2L)).thenReturn(Optional.of(u));

        assertThat(resolver.resolve()).contains(2L);
    }

    @Test
    void skipsBotSelfConversation() {
        ConversationEntity selfConversation = conversation(1L);
        ConversationEntity realConversation = conversation(2L);
        UserEntity bot = user(1L, "2142954009");
        UserEntity real = user(2L, "1541523162");

        when(conversationRepository.findByStatusOrderByLastMessageAtDesc("ACTIVE"))
                .thenReturn(List.of(selfConversation, realConversation));
        when(userRepository.findById(1L)).thenReturn(Optional.of(bot));
        when(userRepository.findById(2L)).thenReturn(Optional.of(real));

        assertThat(resolver.resolve()).contains(2L);
    }

    @Test
    void fallsBackToFirstNonSelfUserWithoutConversations() {
        UserEntity bot = user(1L, "2142954009");
        UserEntity real = user(2L, "1541523162");

        when(conversationRepository.findByStatusOrderByLastMessageAtDesc("ACTIVE")).thenReturn(List.of());
        when(userRepository.findAll()).thenReturn(List.of(bot, real));

        assertThat(resolver.resolve()).contains(2L);
    }

    @Test
    void isEmptyWhenOnlyBotUserExists() {
        UserEntity bot = user(1L, "2142954009");
        when(conversationRepository.findByStatusOrderByLastMessageAtDesc("ACTIVE")).thenReturn(List.of());
        when(userRepository.findAll()).thenReturn(List.of(bot));
        when(userRepository.findById(anyLong())).thenReturn(Optional.empty());

        assertThat(resolver.resolve()).isEmpty();
    }

    @Test
    void detectsSelfId() {
        assertThat(resolver.isSelf("2142954009")).isTrue();
        assertThat(resolver.isSelf("1541523162")).isFalse();
        assertThat(resolver.isSelf(null)).isFalse();
    }
}
